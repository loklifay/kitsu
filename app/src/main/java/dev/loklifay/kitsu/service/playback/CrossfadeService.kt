package dev.loklifay.kitsu.service.playback

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.OutputModeSettings
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.SpectrumFrames
import dev.loklifay.kitsu.service.playback.dsp.KitsuRenderersFactory
import dev.loklifay.kitsu.service.playback.dsp.kitsuLoadControl
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fades the next track in on a second [ExoPlayer]; the handover rides the primary's own transition, so history
 * sees an ordinary track change. Service-scoped: a process-wide instance would hand the next service a released player.
 */
@UnstableApi
@ServiceScoped
class CrossfadeService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dspSettings: AudioDspSettings,
    private val replayGainState: ReplayGainState,
    private val spectrumFrames: SpectrumFrames,
    private val outputMode: OutputModeSettings,
    private val silenceBoundaries: SilenceBoundaries,
    private val volume: PlaybackVolume,
    private val trackParameters: TrackPlaybackParameters,
    private val scope: CoroutineScope,
) {
    private var primary: ExoPlayer? = null
    private var secondaryPlayer: ExoPlayer? = null
    private var triggerJob: Job? = null
    private var fadeJob: Job? = null
    private var baselineJob: Job? = null

    private var targetIndex = C.INDEX_UNSET
    private var targetItem: MediaItem? = null

    /** The next fade ignores the mode (a preview from settings). */
    private var previewRequested = false

    /** Builds the player for the queue entry with the given window uid. */
    internal var secondaryPlayerFactory: (queueEntry: Any) -> ExoPlayer = ::buildSecondaryPlayer

    private val currentSettings = MutableStateFlow(CrossfadeSettings.OFF)
    val settings: StateFlow<CrossfadeSettings> = currentSettings.asStateFlow()

    val isCrossfading: Boolean
        get() = secondaryPlayer != null

    private val primaryListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) cancelCrossfade()
            scheduleTrigger()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val arrived = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION &&
                newPosition.mediaItemIndex == targetIndex
            if (newPosition.mediaItemIndex != oldPosition.mediaItemIndex) previewRequested = false
            if (arrived) handOver() else cancelCrossfade()
            scheduleTrigger()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // A reorder or removal can move the incoming track; an item updated in place does not.
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !fadeStillLeadsToTarget()) cancelCrossfade()
            scheduleTrigger()
        }

        // Both can change which track comes next; a fade into the new one takes what is left of the track.
        override fun onRepeatModeChanged(repeatMode: Int) {
            if (!fadeStillLeadsToTarget()) cancelCrossfade()
            scheduleTrigger()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (!fadeStillLeadsToTarget()) cancelCrossfade()
            scheduleTrigger()
        }

        // The duration is unknown until the track is prepared.
        override fun onPlaybackStateChanged(playbackState: Int) = scheduleTrigger()

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            followTrackParameters()
            scheduleTrigger()
        }
    }

    /** Follows [player] while [settings] has the crossfade on; calling it again only re-reads them. */
    fun configure(settings: CrossfadeSettings, player: ExoPlayer) {
        currentSettings.value = settings
        if (!settings.enabled) {
            stopMonitoring()
            return
        }
        if (primary !== player) {
            stopMonitoring()
            primary = player
            player.addListener(primaryListener)
        }
        scheduleTrigger()
    }

    fun fadesOutOf(player: Player, index: Int): Boolean {
        val next = player.currentTimeline.getNextWindowIndex(index, player.repeatMode, player.shuffleModeEnabled)
        if (next == C.INDEX_UNSET) return false
        val applied = settings.value
        val outgoing = player.getMediaItemAt(index)
        val incoming = player.getMediaItemAt(next)
        val gapMs = if (applied.measuresJoints) silenceBoundaries.gapMs(outgoing, incoming) else null
        return applied.fades(outgoing, incoming, player.shuffleModeEnabled, gapMs)
    }

    /** Seeks to where the fade begins and fades the transition there, regardless of the mode. */
    fun preview() {
        if (primary == null) return
        previewRequested = true
        scheduleTrigger()
    }

    fun release() = stopMonitoring()

    private fun stopMonitoring() {
        cancelCrossfade()
        previewRequested = false
        triggerJob?.cancel()
        triggerJob = null
        primary?.removeListener(primaryListener)
        primary = null
    }

    /**
     * Sleeps until the fade is due; every event that moves the position or speed reschedules the wait.
     */
    private fun scheduleTrigger() {
        triggerJob?.cancel()
        val player = primary ?: return
        val fadeMs = settings.value.durationMs
        if (fadeMs <= 0 || isCrossfading || !player.isPlaying) return
        triggerJob = scope.launch {
            while (isActive) {
                val duration = player.duration
                if (duration == C.TIME_UNSET || duration <= fadeMs * 2) return@launch
                val speed = player.playbackParameters.speed.takeIf { it > 0f } ?: 1f
                val remainingMs = ((duration - player.currentPosition) / speed).toLong()
                val untilFadeMs = remainingMs - fadeMs
                if (untilFadeMs > 0 && previewRequested) {
                    // The seek comes back as a discontinuity, which schedules the fade from there.
                    player.seekTo(duration - (fadeMs * speed).toLong())
                    return@launch
                }
                if (untilFadeMs <= 0) {
                    if (remainingMs >= MIN_FADE_MS) startCrossfade(player, remainingMs)
                    return@launch
                }
                delay(untilFadeMs)
            }
        }
    }

    /** The fade lasts exactly what is left of the track, so it ends where the primary moves on. */
    private fun startCrossfade(player: ExoPlayer, fadeMs: Long) {
        val current = player.currentMediaItemIndex
        val index = player.currentTimeline.getNextWindowIndex(current, player.repeatMode, player.shuffleModeEnabled)
        if (index == C.INDEX_UNSET) return
        val previewed = previewRequested
        previewRequested = false
        if (!previewed && !fadesOutOf(player, current)) return

        val applied = settings.value
        KitsuLog.d(TAG, "Starting crossfade, duration=${fadeMs}ms, curve=${applied.curve}, mode=${applied.mode}")
        val item = player.getMediaItemAt(index)
        val secondary = secondaryPlayerFactory(player.currentTimeline.getWindow(index, Timeline.Window()).uid)
        // Fading into silence would waste the fade: the incoming track starts where its sound does.
        val startMs = if (applied.followsSilence) {
            silenceBoundaries.soundStartMs(item)
        } else {
            silenceBoundaries.contentStartMs(item)
        }
        secondary.setMediaItem(item, startMs)
        // The track's own speed and pitch from its first note, not the outgoing track's until the handover.
        secondary.playbackParameters = trackParameters.effectiveFor(item, player.playbackParameters)
        // One session for both: the platform audio effects hang off the session.
        player.audioSessionId.takeIf { it != C.AUDIO_SESSION_ID_UNSET }?.let(secondary::setAudioSessionId)
        volume.startCrossfade(secondary)
        secondary.prepare()
        secondary.playWhenReady = true
        secondaryPlayer = secondary
        targetIndex = index
        targetItem = item

        fadeJob = scope.launch { fadeOnceReady(player, secondary, fadeMs) }
        baselineJob = scope.launch { trackParameters.baseline.drop(1).collect { followTrackParameters() } }
    }

    /**
     * The outgoing track fades only once the incoming one sounds, or a slow open leaves a dip. An
     * incoming track that fails or is not ready in time is dropped and the outgoing one plays out whole.
     */
    private suspend fun fadeOnceReady(player: ExoPlayer, secondary: ExoPlayer, fadeMs: Long) {
        val ready = withTimeoutOrNull(fadeMs - MIN_FADE_MS) { secondary.awaitReady() } == true
        val speed = player.playbackParameters.speed.takeIf { it > 0f } ?: 1f
        val remainingMs = ((player.duration - player.currentPosition) / speed).toLong()
        if (!ready || remainingMs < MIN_FADE_MS) {
            KitsuLog.d(TAG, "Crossfade dropped: the incoming track was not ready in time")
            releaseSecondaryPlayer()
            return
        }
        performFade(player)
    }

    /** A speed or pitch set while both tracks sound reaches the incoming one too, unless it keeps its own. */
    private fun followTrackParameters() {
        val player = primary ?: return
        val secondary = secondaryPlayer ?: return
        val item = targetItem ?: return
        val parameters = trackParameters.effectiveFor(item, player.playbackParameters)
        if (secondary.playbackParameters != parameters) secondary.playbackParameters = parameters
    }

    private fun fadeStillLeadsToTarget(): Boolean {
        if (!isCrossfading) return true
        val player = primary ?: return false
        return targetIndex in 0 until player.mediaItemCount &&
            player.getMediaItemAt(targetIndex).mediaId == targetItem?.mediaId &&
            player.currentTimeline.getNextWindowIndex(
                player.currentMediaItemIndex,
                player.repeatMode,
                player.shuffleModeEnabled,
            ) == targetIndex
    }

    private fun handOver() {
        val player = primary ?: return
        val position = secondaryPlayer?.currentPosition ?: return
        releaseSecondaryPlayer()
        player.seekTo(position)
        KitsuLog.d(TAG, "Crossfade complete")
    }

    private fun cancelCrossfade() {
        if (!isCrossfading) return
        releaseSecondaryPlayer()
    }

    /**
     * Runs on the outgoing track's position, so it ends where that track does at any speed. A late main
     * thread delays a step, not the curve.
     */
    private suspend fun performFade(player: ExoPlayer) {
        val startMs = player.currentPosition
        val spanMs = (player.duration - startMs).coerceAtLeast(1L)
        while (true) {
            val progress = ((player.currentPosition - startMs).toFloat() / spanMs).coerceIn(0f, 1f)
            val gains = settings.value.curve.gains(progress)
            volume.crossfadeStep(gains.outgoing, gains.incoming)
            if (progress >= 1f) return
            delay(FADE_STEP_MS)
        }
    }

    private fun buildSecondaryPlayer(queueEntry: Any): ExoPlayer = ExoPlayer.Builder(context)
        // The track fading in has to sound like the one fading out, so it carries the same DSP and mode.
        .setRenderersFactory(
            KitsuRenderersFactory(
                context,
                dspSettings,
                replayGainState,
                spectrumFrames,
                outputMode,
                queueEntry = queueEntry,
            ),
        )
        .setLoadControl(kitsuLoadControl())
        .setMediaSourceFactory(TrimmableMediaSourceFactory(context))
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .setUsage(C.USAGE_MEDIA)
                .build(),
            false,
        )
        .build()

    private fun releaseSecondaryPlayer() {
        fadeJob?.cancel()
        fadeJob = null
        baselineJob?.cancel()
        baselineJob = null
        volume.endCrossfade()
        secondaryPlayer?.release()
        secondaryPlayer = null
        targetIndex = C.INDEX_UNSET
        targetItem = null
    }

    private companion object {
        const val TAG = "CrossfadeService"
        const val FADE_STEP_MS = 50L

        /** A fade shorter than this after a seek into the last moments of a track is not worth a player. */
        const val MIN_FADE_MS = 500L
    }
}

/** True once the player can play, false when it fails first. */
private suspend fun Player.awaitReady(): Boolean {
    if (playbackState == Player.STATE_READY) return true
    if (playerError != null) return false
    return suspendCancellableCoroutine { continuation ->
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState != Player.STATE_READY) return
                removeListener(this)
                continuation.resume(true)
            }

            override fun onPlayerError(error: PlaybackException) {
                removeListener(this)
                continuation.resume(false)
            }
        }
        addListener(listener)
        continuation.invokeOnCancellation { removeListener(listener) }
    }
}
