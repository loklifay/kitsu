package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.util.ElapsedClock
import dev.loklifay.kitsu.util.WallClock
import javax.inject.Inject

/**
 * How long the playing track has been heard (pauses excluded) and the last finished listen. Attached before
 * its readers, so on the same player event [lastListen] already describes the track that left.
 */
@UnstableApi
@ServiceScoped
class ListeningTimer @Inject constructor(
    /** When a listen started, as history stores it. */
    private val clock: WallClock,
    /** How long it was heard: a clock set back mid-track must not take listening time away. */
    private val elapsed: ElapsedClock,
) : PlaybackComponent {

    /** One listen, attributed to the track it belonged to, not the one that follows. */
    data class Listen(
        val trackId: Long,
        val startedAtMs: Long,
        val playedMs: Long,
        val durationMs: Long,
        val completed: Boolean,
    ) {
        /** Whether the listen counts as a play and is worth scrobbling; see [countsAsHeard]. */
        val heard: Boolean
            get() = countsAsHeard(playedMs, durationMs)
    }

    private var host: PlaybackHost? = null

    private var trackId = 0L
    private var durationMs = 0L
    private var startedAtMs = 0L
    private var accumulatedMs = 0L
    private var playingSinceMs = 0L

    /** The listen the last player event ended, or null when it ended none. */
    var lastListen: Listen? = null
        private set

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            lastListen = finish(completed = reason in RAN_TO_ITS_END)
            if (mediaItem != null) start(mediaItem)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) lastListen = finish(completed = true)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) resume() else pause()
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)
    }

    override fun detach() {
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
    }

    /**
     * The listen in progress, without ending it, for components torn down before the player reports a stop.
     */
    fun current(): Listen? = snapshot(completed = false)

    private fun finish(completed: Boolean): Listen? = snapshot(completed)?.also {
        trackId = 0L
        durationMs = 0L
        startedAtMs = 0L
        accumulatedMs = 0L
        playingSinceMs = 0L
    }

    private fun snapshot(completed: Boolean): Listen? {
        if (startedAtMs == 0L) return null
        return Listen(
            trackId = trackId,
            startedAtMs = startedAtMs,
            playedMs = accumulatedMs + heardSinceResume(),
            durationMs = durationMs,
            completed = completed,
        )
    }

    private fun start(mediaItem: MediaItem) {
        trackId = mediaItem.mediaId.toLongOrNull() ?: 0L
        durationMs = mediaItem.mediaMetadata.durationMs ?: 0L
        startedAtMs = clock.nowMs()
        accumulatedMs = 0L
        playingSinceMs = if (host?.sessionPlayer?.isPlaying == true) elapsed.elapsedMs() else 0L
    }

    private fun resume() {
        if (startedAtMs == 0L || playingSinceMs != 0L) return
        playingSinceMs = elapsed.elapsedMs()
    }

    private fun pause() {
        accumulatedMs += heardSinceResume()
        playingSinceMs = 0L
    }

    private fun heardSinceResume(): Long = if (playingSinceMs == 0L) 0L else elapsed.elapsedMs() - playingSinceMs

    private companion object {
        /** Only these hand over at the end of a track; a skip or a seek leaves it unfinished. */
        val RAN_TO_ITS_END = setOf(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
    }
}

/** Half the track, or four minutes; a stream has no length to halve, so only the cap can decide. */
internal fun countsAsHeard(playedMs: Long, durationMs: Long): Boolean =
    playedMs >= HEARD_CAP_MS || (durationMs > 0 && playedMs >= durationMs / 2)

/** Four minutes, the point past which even a long track counts however much is left. */
internal const val HEARD_CAP_MS = 4 * 60 * 1000L
