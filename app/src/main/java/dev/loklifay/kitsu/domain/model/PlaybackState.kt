package dev.loklifay.kitsu.domain.model

import androidx.media3.common.Player

/** Decouples UI from Media3 types. */
data class PlaybackState(
    val playbackStatus: PlaybackStatus = PlaybackStatus.IDLE,
    val currentTrack: Track? = null,
    val currentIndex: Int = 0,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val queueSize: Int = 0,
    /** Bumped on any change of queue contents or order; a reorder leaves [queueSize] and [currentIndex] alone. */
    val queueVersion: Int = 0,
    /**
     * Counts track starts; repeating one track starts it again without changing [currentIndex].
     */
    val trackTransitions: Int = 0,
    /** Counts the queue running out: the last track's end, which starts no other track. */
    val queueEnds: Int = 0,
    val playbackSpeed: Float = 1f,
    /** A frequency ratio, 1 for the recording's own pitch. */
    val playbackPitch: Float = 1f,
) {
    val progress: Float
        get() = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f

    /** Track starts plus the queue's ends: the last track's end starts nothing, and a repeat moves no index. */
    val trackEnds: Int
        get() = trackTransitions + queueEnds

    val isPlaying: Boolean
        get() = playbackStatus == PlaybackStatus.PLAYING
}

/** Every field but the two the tick moves, spelled out to avoid a `copy` per tick; new fields belong here. */
internal fun equalApartFromPosition(old: PlaybackState, new: PlaybackState): Boolean =
    old.playbackStatus == new.playbackStatus &&
        old.currentTrack == new.currentTrack &&
        old.currentIndex == new.currentIndex &&
        old.durationMs == new.durationMs &&
        old.shuffleEnabled == new.shuffleEnabled &&
        old.repeatMode == new.repeatMode &&
        old.queueSize == new.queueSize &&
        old.queueVersion == new.queueVersion &&
        old.trackTransitions == new.trackTransitions &&
        old.queueEnds == new.queueEnds &&
        old.playbackSpeed == new.playbackSpeed &&
        old.playbackPitch == new.playbackPitch

enum class PlaybackStatus {
    IDLE,
    PLAYING,
    PAUSED,
    ERROR,
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
    ;

    fun toMedia3RepeatMode(): Int = when (this) {
        OFF -> Player.REPEAT_MODE_OFF
        ALL -> Player.REPEAT_MODE_ALL
        ONE -> Player.REPEAT_MODE_ONE
    }

    companion object {
        fun fromMedia3RepeatMode(mode: Int): RepeatMode = when (mode) {
            Player.REPEAT_MODE_ALL -> ALL
            Player.REPEAT_MODE_ONE -> ONE
            else -> OFF
        }

        /** The order every surface that cycles repeat follows: off → all → one → off. */
        fun cycleMedia3RepeatMode(mode: Int): Int = when (fromMedia3RepeatMode(mode)) {
            OFF -> ALL
            ALL -> ONE
            ONE -> OFF
        }.toMedia3RepeatMode()
    }
}
