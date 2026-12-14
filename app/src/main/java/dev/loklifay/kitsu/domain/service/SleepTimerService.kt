package dev.loklifay.kitsu.domain.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.MainActivity
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.util.ElapsedClock
import dev.loklifay.kitsu.util.formatDuration
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Sleep timer countdown and stop-after-N-tracks; a singleton so it outlives ViewModels.
 * The fade-out level is a function of the time left until playback stops.
 */
@Singleton
class SleepTimerService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playbackManager: PlaybackManager,
    private val shakeDetectorService: ShakeDetectorService,
    private val clock: ElapsedClock,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var countdownJob: Job? = null
    private var fadeOutJob: Job? = null
    private var tracksRemainingJob: Job? = null
    private var restoreJob: Job? = null

    /** The last level requested from the player. */
    private var level = 1f

    /** Length of the running fade, shorter when less time was left; null while nothing fades. */
    private var fadeSpanMs: Long? = null

    /** Track ends already counted, as `trackEnds` counts them. */
    private var seenTrackEnds = 0

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val powerManager = context.getSystemService(PowerManager::class.java)

    private val openIntent by lazy {
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
    private val cancelIntent by lazy {
        PendingIntent.getBroadcast(
            context,
            CANCEL_REQUEST_CODE,
            Intent(ACTION_CANCEL_SLEEP_TIMER).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
    private val extendIntent by lazy {
        PendingIntent.getBroadcast(
            context,
            EXTEND_REQUEST_CODE,
            Intent(ACTION_EXTEND_SLEEP_TIMER).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    /** When the countdown is due, on the same clock the remaining time is measured against. */
    private var deadlineMs = 0L

    init {
        ensureNotificationChannel()
        extendOnShakeWhileActive()
    }

    fun startTimer(
        durationMinutes: Int,
        action: SleepTimerAction = SleepTimerAction.PAUSE,
        fadeOutDurationSec: Int = 0,
    ) {
        cancel()
        val totalMs = durationMinutes * 60_000L
        _state.value = SleepTimerState(
            isActive = true,
            mode = SleepTimerMode.COUNTDOWN,
            totalMs = totalMs,
            remainingMs = totalMs,
            action = action,
            fadeOutDurationSec = fadeOutDurationSec,
        )
        startCountdown()
        startFade()
    }

    fun startAfterTracks(
        trackCount: Int,
        action: SleepTimerAction = SleepTimerAction.PAUSE,
        fadeOutDurationSec: Int = 0,
    ) {
        cancel()
        _state.value = SleepTimerState(
            isActive = true,
            mode = SleepTimerMode.AFTER_TRACKS,
            tracksRemaining = trackCount,
            action = action,
            fadeOutDurationSec = fadeOutDurationSec,
        )
        startTrackCounter()
        startFade()
    }

    fun startEndOfTrack(action: SleepTimerAction = SleepTimerAction.PAUSE, fadeOutDurationSec: Int = 0) {
        startAfterTracks(1, action, fadeOutDurationSec)
    }

    fun extend(minutes: Int = 5) {
        val current = _state.value
        if (!current.isActive || current.mode != SleepTimerMode.COUNTDOWN) return

        val extraMs = minutes * 60_000L
        deadlineMs += extraMs
        _state.update {
            it.copy(
                remainingMs = it.remainingMs + extraMs,
                totalMs = it.totalMs + extraMs,
            )
        }
        updateFade()
    }

    fun extendByTracks(tracks: Int = 1) {
        val current = _state.value
        if (!current.isActive || current.mode != SleepTimerMode.AFTER_TRACKS) return

        _state.update { it.copy(tracksRemaining = it.tracksRemaining + tracks) }
        updateFade()
        updateNotification(_state.value)
    }

    fun cancel() {
        countdownJob?.cancel()
        fadeOutJob?.cancel()
        tracksRemainingJob?.cancel()
        restoreJob?.cancel()
        countdownJob = null
        fadeOutJob = null
        tracksRemainingJob = null
        restoreJob = null
        stopFade()
        dismissNotification()
        _state.value = SleepTimerState()
    }

    /**
     * Counts down against a deadline: Doze throttles the coroutine, so subtracting ticks would run long.
     */
    private fun startCountdown() {
        countdownJob?.cancel()
        deadlineMs = clock.elapsedMs() + _state.value.remainingMs
        countdownJob = scope.launch {
            while (true) {
                val remaining = (deadlineMs - clock.elapsedMs()).coerceAtLeast(0)
                _state.update { it.copy(remainingMs = remaining) }
                if (remaining == 0L) break
                // Nobody reads it behind a dark screen; the first tick after the screen lights up catches up.
                if (powerManager.isInteractive) updateNotification(_state.value)
                delay(minOf(TICK_INTERVAL_MS, remaining))
            }
            executeAction()
        }
    }

    /** Only while a timer runs, with exactly one start and one stop per run. */
    private fun extendOnShakeWhileActive() {
        scope.launch {
            _state.map { it.isActive }.distinctUntilChanged().collectLatest { active ->
                if (!active) return@collectLatest
                shakeDetectorService.startListening()
                try {
                    shakeDetectorService.shakeEvents.collect {
                        when (_state.value.mode) {
                            SleepTimerMode.COUNTDOWN -> extend(SHAKE_EXTEND_MINUTES)
                            SleepTimerMode.AFTER_TRACKS -> extendByTracks(SHAKE_EXTEND_TRACKS)
                        }
                    }
                } finally {
                    shakeDetectorService.stopListening()
                }
            }
        }
    }

    private fun startTrackCounter() {
        tracksRemainingJob?.cancel()
        seenTrackEnds = playbackManager.playbackState.value.trackEnds
        tracksRemainingJob = scope.launch {
            playbackManager.playbackState
                .map { it.trackEnds }
                .distinctUntilChanged()
                .collect { transitions ->
                    // Several tracks can finish between two published states.
                    val counted = (transitions - seenTrackEnds).coerceAtLeast(0)
                    seenTrackEnds = transitions
                    if (counted == 0) return@collect
                    val remaining = _state.value.tracksRemaining - counted
                    _state.update { it.copy(tracksRemaining = remaining) }
                    updateNotification(_state.value)
                    if (remaining <= 0) executeAction()
                }
        }
        updateNotification(_state.value)
    }

    /** Runs only while music plays: a pause restores the full level, and resuming continues the fade. */
    private fun startFade() {
        fadeOutJob?.cancel()
        if (_state.value.fadeOutMs <= 0) return
        fadeOutJob = scope.launch {
            playbackManager.playbackState.map { it.isPlaying }.distinctUntilChanged().collectLatest { playing ->
                if (!playing) {
                    setLevel(1f)
                    return@collectLatest
                }
                while (true) delay(updateFade())
            }
        }
    }

    /** Returns how long the level holds. */
    private fun updateFade(): Long {
        val timer = _state.value
        val fadeMs = timer.fadeOutMs
        if (fadeMs <= 0 || awaitsTrackCount(timer)) return FADE_STEP_MS
        val leftMs = millisUntilStop(timer)
        if (leftMs == null || leftMs >= fadeMs) {
            stopFade()
            return leftMs?.let { (it - fadeMs).coerceIn(FADE_STEP_MS, TICK_INTERVAL_MS) } ?: TICK_INTERVAL_MS
        }
        if (timer.endsWithTrack && leftMs <= TRACK_TAIL_MS) executeAction() else lowerTo(leftMs)
        return FADE_STEP_MS
    }

    private fun lowerTo(leftMs: Long) {
        val spanMs = fadeSpanMs ?: leftMs.coerceAtLeast(1L).also { fadeSpanMs = it }
        _state.update { it.copy(isFadingOut = true) }
        if (playbackManager.playbackState.value.isPlaying) setLevel(leftMs.toFloat() / spanMs)
    }

    /** True when a track just ended and is not counted yet: the position already belongs to the next one. */
    private fun awaitsTrackCount(timer: SleepTimerState): Boolean = timer.mode == SleepTimerMode.AFTER_TRACKS &&
        seenTrackEnds != playbackManager.playbackState.value.trackEnds

    /** Real time at the current speed; null while no stop is known. */
    private fun millisUntilStop(timer: SleepTimerState): Long? {
        if (timer.mode == SleepTimerMode.COUNTDOWN) return (deadlineMs - clock.elapsedMs()).coerceAtLeast(0L)
        val playing = playbackManager.playbackState.value
        if (!timer.endsWithTrack || playing.durationMs <= 0) return null
        // The state's position can be a quarter of a second old.
        val positionMs = playbackManager.livePosition()
            ?.takeIf { it.mediaId == playing.currentTrack?.id?.toString() }?.positionMs ?: playing.positionMs
        val speed = playing.playbackSpeed.takeIf { it > 0f } ?: 1f
        return ((playing.durationMs - positionMs) / speed).toLong().coerceAtLeast(0L)
    }

    private fun stopFade() {
        fadeSpanMs = null
        setLevel(1f)
        if (_state.value.isFadingOut) _state.update { it.copy(isFadingOut = false) }
    }

    private fun setLevel(value: Float) {
        val wanted = value.coerceIn(0f, 1f)
        if (wanted == level) return
        level = wanted
        playbackManager.setVolume(wanted)
    }

    private fun executeAction() {
        playbackManager.pause()
        dismissNotification()
        _state.value = SleepTimerState(lastFinishedAt = System.currentTimeMillis())
        fadeSpanMs = null
        // Delayed: audio already in the output would sound at full level.
        restoreJob = scope.launch {
            delay(RESTORE_DELAY_MS)
            setLevel(1f)
        }
        countdownJob?.cancel()
        tracksRemainingJob?.cancel()
        fadeOutJob?.cancel()
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            context.getString(R.string.sleep_timer_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.sleep_timer_channel_description)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun updateNotification(state: SleepTimerState) {
        if (!state.isActive) {
            dismissNotification()
            return
        }

        val contentText = when (state.mode) {
            SleepTimerMode.COUNTDOWN -> context.getString(
                R.string.sleep_timer_notif_remaining,
                state.formattedRemaining,
            )

            SleepTimerMode.AFTER_TRACKS -> context.getString(
                R.string.sleep_timer_notif_tracks_remaining,
                state.tracksRemaining,
            )
        }

        val builder = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_music_note)
            .setContentTitle(context.getString(R.string.sleep_timer_notif_title))
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .addAction(
                0,
                context.getString(R.string.sleep_timer_notif_cancel),
                cancelIntent,
            )

        if (state.mode == SleepTimerMode.COUNTDOWN) {
            builder.addAction(
                0,
                context.getString(R.string.sleep_timer_notif_extend),
                extendIntent,
            )
            builder.setProgress(
                PROGRESS_SCALE,
                (state.progress * PROGRESS_SCALE).toInt(),
                false,
            )
        }

        notificationManager.notify(NOTIFICATION_ID, builder.build())
    }

    private fun dismissNotification() {
        notificationManager.cancel(NOTIFICATION_ID)
    }

    fun handleBroadcastAction(action: String) {
        when (action) {
            ACTION_CANCEL_SLEEP_TIMER -> cancel()
            ACTION_EXTEND_SLEEP_TIMER -> extend()
        }
    }

    companion object {
        /** Notification progress is reported in permille so the bar moves smoothly. */
        private const val PROGRESS_SCALE = 1000
        private const val TICK_INTERVAL_MS = 1000L
        private const val FADE_STEP_MS = 100L
        private const val RESTORE_DELAY_MS = 500L

        /** Stopping this close to the end leaves no time for the next track to start. */
        private const val TRACK_TAIL_MS = 150L
        private const val SHAKE_EXTEND_MINUTES = 5
        private const val SHAKE_EXTEND_TRACKS = 1
        private const val NOTIFICATION_CHANNEL_ID = "kitsu_sleep_timer"
        private const val NOTIFICATION_ID = 1003
        private const val CANCEL_REQUEST_CODE = 2001
        private const val EXTEND_REQUEST_CODE = 2002
        const val ACTION_CANCEL_SLEEP_TIMER = "dev.loklifay.kitsu.CANCEL_SLEEP_TIMER"
        const val ACTION_EXTEND_SLEEP_TIMER = "dev.loklifay.kitsu.EXTEND_SLEEP_TIMER"
    }
}

data class SleepTimerState(
    val isActive: Boolean = false,
    val mode: SleepTimerMode = SleepTimerMode.COUNTDOWN,
    val totalMs: Long = 0L,
    val remainingMs: Long = 0L,
    val tracksRemaining: Int = 0,
    val action: SleepTimerAction = SleepTimerAction.PAUSE,
    val fadeOutDurationSec: Int = 0,
    val isFadingOut: Boolean = false,
    val lastFinishedAt: Long = 0L,
) {
    /** The playing track is the last one the timer lets through. */
    val endsWithTrack: Boolean
        get() = isActive && mode == SleepTimerMode.AFTER_TRACKS && tracksRemaining == 1

    /** 0 when the timer does not run or stops without a fade. */
    val fadeOutMs: Long
        get() = if (isActive && action == SleepTimerAction.FADE_OUT_PAUSE) fadeOutDurationSec * 1000L else 0L

    val progress: Float
        get() = if (totalMs > 0) remainingMs.toFloat() / totalMs else 0f

    /** Countdown only: the track count is a plural and belongs to whoever has a resource lookup. */
    val formattedRemaining: String
        get() = remainingMs.formatDuration()
}

enum class SleepTimerMode {
    COUNTDOWN,
    AFTER_TRACKS,
}

enum class SleepTimerAction {
    PAUSE,
    FADE_OUT_PAUSE,
}
