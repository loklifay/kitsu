package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Guards the seek hang: loading paused 50 s ahead, a seek left 1.35 s of it, and the sink's
 * AudioTrack needs 4 s before it starts. Robolectric for `Uri`, which decides that the file is local.
 */
@RunWith(RobolectricTestRunner::class)
class KitsuLoadControlTest {

    @Test
    fun `a seek near the end of a paused load resumes loading`() {
        val control = kitsuLoadControl().prepared()

        assertFalse(control.shouldContinueLoading(parameters(bufferedMs = 50_000)))
        assertTrue(control.shouldContinueLoading(parameters(bufferedMs = 1_350)))
    }

    @Test
    fun `the stock control leaves that load paused, which was the hang`() {
        val control = DefaultLoadControl().prepared()

        assertFalse(control.shouldContinueLoading(parameters(bufferedMs = 50_000)))
        assertFalse(control.shouldContinueLoading(parameters(bufferedMs = 1_350)))
    }

    @Test
    fun `at double speed loading resumes before the AudioTrack could run dry`() {
        val control = kitsuLoadControl().prepared()

        assertFalse(control.shouldContinueLoading(parameters(bufferedMs = 50_000, speed = 2f)))
        assertTrue(control.shouldContinueLoading(parameters(bufferedMs = AUDIO_TRACK_MS * 2 + 500, speed = 2f)))
    }

    private fun LoadControl.prepared(): LoadControl = apply { onPrepared(PLAYER) }

    private fun parameters(bufferedMs: Long, speed: Float = 1f): LoadControl.Parameters {
        val timeline = SinglePeriodTimeline(
            DURATION_US,
            true,
            false,
            false,
            null,
            MediaItem.fromUri("file:///storage/emulated/0/Music/track.m4a"),
        )
        return LoadControl.Parameters(
            PLAYER,
            timeline,
            MediaSource.MediaPeriodId(timeline.getUidOfPeriod(0)),
            POSITION_US,
            bufferedMs * 1_000,
            speed,
            true,
            false,
            0L,
            0L,
        )
    }

    private companion object {
        val PLAYER = PlayerId("test")
        const val DURATION_US = 198_000_000L
        const val POSITION_US = 79_631_000L
        const val AUDIO_TRACK_MS = 4_000L
    }
}
