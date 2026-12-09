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
import dev.loklifay.kitsu.domain.model.PlaybackState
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

/** Sleep timer countdown, fade-out and stop-after-N-tracks; a singleton so it outlives ViewModels. */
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
    }

    fun startEndOfTrack(action: SleepTimerAction = SleepTimerAction.PAUSE, fadeOutDurationSec: Int = 0) {
        startAfterTracks(1, action, fadeOutDurationSec)
    }

    fun extend(minutes: Int = 5) {
        val current = _state.value
        if (!current.isActive || current.mode != SleepTimerMode.COUNTDOWN) return

        val extraMs = minutes * 60_000L
        // Fading, the old deadline is behind: the added minutes count from now.
        val resumed = stopFadeOut()
        deadlineMs += extraMs
        _state.update {
            it.copy(
                remainingMs = it.remainingMs + extraMs,
                totalMs = it.totalMs + extraMs,
            )
        }
        if (resumed) startCountdown()
    }

    fun extendByTracks(tracks: Int = 1) {
        val current = _state.value
        if (!current.isActive || current.mode != SleepTimerMode.AFTER_TRACKS) return

        val resumed = stopFadeOut()
        _state.update { it.copy(tracksRemaining = it.tracksRemaining + tracks) }
        if (resumed) startTrackCounter() else updateNotification(_state.value)
    }

    /** An extension during the fade takes the timer back to counting, at full volume; true when it did. */
    private fun stopFadeOut(): Boolean {
        if (!_state.value.isFadingOut) return false
        fadeOutJob?.cancel()
        fadeOutJob = null
        playbackManager.setVolume(1f)
        _state.update { it.copy(isFadingOut = false) }
        return true
    }

    fun cancel() {
        // A cut-short fade-out leaves the volume down; nothing else restores it.
        if (_state.value.isFadingOut) playbackManager.setVolume(1f)
        countdownJob?.cancel()
        fadeOutJob?.cancel()
        tracksRemainingJob?.cancel()
        countdownJob = null
        fadeOutJob = null
        tracksRemainingJob = null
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
            onTimerFinished()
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
        tracksRemainingJob = scope.launch {
            // Track starts, not queue positions: repeating one track never moves currentIndex. The last
            // track's end starts nothing, so the queue running out counts as well.
            val finished = { state: PlaybackState -> state.trackTransitions + state.queueEnds }
            var seen = finished(playbackManager.playbackState.value)
            playbackManager.playbackState
                .map(finished)
                .distinctUntilChanged()
                .collect { transitions ->
                    // Several tracks can finish between two published states.
                    val counted = (transitions - seen).coerceAtLeast(0)
                    seen = transitions
                    if (counted == 0) return@collect
                    val remaining = _state.value.tracksRemaining - counted
                    _state.update { it.copy(tracksRemaining = remaining) }
                    updateNotification(_state.value)
                    if (remaining <= 0) {
                        onTimerFinished()
                        tracksRemainingJob?.cancel()
                    }
                }
        }
        updateNotification(_state.value)
    }

    private fun onTimerFinished() {
        val current = _state.value
        if (current.fadeOutDurationSec > 0 && current.action == SleepTimerAction.FADE_OUT_PAUSE) {
            performFadeOut(current.fadeOutDurationSec)
        } else {
            executeAction()
        }
    }

    private fun performFadeOut(durationSec: Int) {
        fadeOutJob?.cancel()
        _state.update { it.copy(isFadingOut = true) }
        fadeOutJob = scope.launch {
            val steps = durationSec * FADE_STEPS_PER_SECOND
            val delayPerStep = 1000L / FADE_STEPS_PER_SECOND
            // A new timer in the 500 ms after the pause cancels this job; the volume must come back anyway.
            try {
                for (i in steps downTo 0) {
                    val volume = i.toFloat() / steps
                    playbackManager.setVolume(volume)
                    delay(delayPerStep)
                }
                executeAction()
                delay(500)
            } finally {
                playbackManager.setVolume(1f)
            }
        }
    }

    private fun executeAction() {
        playbackManager.pause()
        dismissNotification()
        _state.value = SleepTimerState(lastFinishedAt = System.currentTimeMillis())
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
        private const val FADE_STEPS_PER_SECOND = 10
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
