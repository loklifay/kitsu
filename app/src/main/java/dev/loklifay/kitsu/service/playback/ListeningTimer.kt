package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.util.ElapsedClock
import dev.loklifay.kitsu.util.WallClock
import javax.inject.Inject

/**
 * How long the playing track has been heard, pauses excluded, and the last finished listen.
 * Attached before its readers, so [lastListen] already describes the track that left on the same player event.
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
        /** Track time covered; differs from real time at another speed. */
        val trackMs: Long,
        val durationMs: Long,
        val completed: Boolean,
        val permissions: ListenPermissions,
    ) {
        /** Whether the listen counts as a play and is worth scrobbling; see [countsAsHeard]. */
        val heard: Boolean
            get() = countsAsHeard(playedMs, durationMs, trackMs)
    }

    private var host: PlaybackHost? = null

    private var trackId = 0L
    private var durationMs = 0L
    private var startedAtMs = 0L
    private var accumulatedMs = 0L
    private var accumulatedTrackMs = 0L
    private var playingSinceMs = 0L
    private var speed = 1f

    /** What the listen may be recorded for; null while unknown. */
    private var listenPermissions: ListenPermissions? = null

    /** What the privacy settings allow now. A listen keeps the strictest value it was heard under. */
    var permissions: ListenPermissions? = null
        set(value) {
            field = value
            // Covers a listen paused before the settings were first read.
            if (startedAtMs != 0L && (playingSinceMs != 0L || listenPermissions == null)) restrict()
        }

    /** Grows with every listen opened, so a reader can detect a new one. */
    var listensOpened = 0
        private set

    /** The listen the last player event ended, or null when it ended none. */
    var lastListen: Listen? = null
        private set

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            lastListen = finish(completed = reason in RAN_TO_ITS_END)
            if (mediaItem != null && host?.sessionPlayer?.isPlaying == true) open(mediaItem)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) lastListen = finish(completed = true)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) resume() else pause()
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            if (playingSinceMs != 0L) {
                pause()
                playingSinceMs = elapsed.elapsedMs()
            }
            speed = playbackParameters.speed
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        speed = host.sessionPlayer.playbackParameters.speed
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
        accumulatedTrackMs = 0L
        playingSinceMs = 0L
        listenPermissions = null
    }

    private fun snapshot(completed: Boolean): Listen? {
        if (startedAtMs == 0L) return null
        return Listen(
            trackId = trackId,
            startedAtMs = startedAtMs,
            playedMs = accumulatedMs + heardSinceResume(),
            trackMs = accumulatedTrackMs + trackHeardSinceResume(),
            durationMs = durationMs,
            completed = completed,
            permissions = listenPermissions.within(permissions) ?: ListenPermissions.NONE,
        )
    }

    private fun open(mediaItem: MediaItem) {
        trackId = mediaItem.mediaId.toLongOrNull() ?: 0L
        durationMs = mediaItem.mediaMetadata.durationMs ?: 0L
        startedAtMs = clock.nowMs()
        playingSinceMs = elapsed.elapsedMs()
        listensOpened++
        restrict()
    }

    /** Also called for the first sound of a track chosen while paused or replayed after the queue ended. */
    private fun resume() {
        if (playingSinceMs != 0L) return
        if (startedAtMs == 0L) {
            host?.sessionPlayer?.currentMediaItem?.let(::open)
            return
        }
        playingSinceMs = elapsed.elapsedMs()
        restrict()
    }

    private fun pause() {
        accumulatedMs += heardSinceResume()
        accumulatedTrackMs += trackHeardSinceResume()
        playingSinceMs = 0L
    }

    private fun restrict() {
        listenPermissions = listenPermissions.within(permissions)
    }

    private fun heardSinceResume(): Long = if (playingSinceMs == 0L) 0L else elapsed.elapsedMs() - playingSinceMs

    private fun trackHeardSinceResume(): Long = (heardSinceResume() * speed).toLong()

    private companion object {
        /** Only these hand over at the end of a track; a skip or a seek leaves it unfinished. */
        val RAN_TO_ITS_END = setOf(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
    }
}

/** Which records a listen may be written to. */
data class ListenPermissions(val history: Boolean, val statistics: Boolean) {
    companion object {
        val NONE = ListenPermissions(history = false, statistics = false)
    }
}

/** What both allow; an unknown one leaves the decision to the other. */
private fun ListenPermissions?.within(other: ListenPermissions?): ListenPermissions? = when {
    this == null -> other
    other == null -> this
    else -> ListenPermissions(history && other.history, statistics && other.statistics)
}

/**
 * Half the track or four minutes; for a stream only the four minutes.
 * The half is measured in track time ([trackMs]), the cap in real time.
 */
internal fun countsAsHeard(playedMs: Long, durationMs: Long, trackMs: Long = playedMs): Boolean =
    playedMs >= HEARD_CAP_MS || (durationMs > 0 && trackMs >= durationMs / 2)

/** Four minutes, the point past which even a long track counts however much is left. */
internal const val HEARD_CAP_MS = 4 * 60 * 1000L
