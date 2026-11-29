@file:OptIn(UnstableApi::class)

package dev.loklifay.kitsu.service.playback.dsp

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink

/**
 * Notices a sink whose position stands still while it plays. ExoPlayer stops the renderers on every rebuffer,
 * so a started sink that does not move is stuck, while the controller's extrapolation keeps running.
 */
internal class StallWatch(
    private val stallMs: Long = STALL_MS,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private var playing = false
    private var lastPositionUs = AudioSink.CURRENT_POSITION_NOT_SET
    private var stillSinceMs = 0L
    private var reported = false

    fun play() {
        playing = true
        restart()
    }

    fun pause() {
        playing = false
    }

    fun flush() = restart()

    /** True once per stall, as soon as [positionUs] has stood still for [stallMs] of playing. */
    fun stalled(positionUs: Long): Boolean {
        val now = clock()
        if (!playing || positionUs != lastPositionUs) {
            lastPositionUs = positionUs
            stillSinceMs = now
            reported = false
            return false
        }
        if (reported || now - stillSinceMs < stallMs) return false
        reported = true
        return true
    }

    private fun restart() {
        lastPositionUs = AudioSink.CURRENT_POSITION_NOT_SET
        stillSinceMs = clock()
        reported = false
    }

    private companion object {
        const val STALL_MS = 2_000L
    }
}
