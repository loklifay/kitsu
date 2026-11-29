package dev.loklifay.kitsu.service.playback

import androidx.media3.exoplayer.source.MediaPeriod
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * A cue image is loaded half a second ahead of where the player sends it, so that the frame holding a
 * track's first sample is not dropped while loading; the player keeps the position it asked for.
 */
class PrerollMediaPeriodTest {

    private val image = mockk<MediaPeriod>(relaxed = true)
    private val period = PrerollMediaPeriod(image)

    @Test
    fun `a seek loads the image earlier and reports the position asked for`() {
        every { image.seekToUs(any()) } answers { firstArg() }

        assertEquals(TRACK_START_US, period.seekToUs(TRACK_START_US))
        verify { image.seekToUs(TRACK_START_US - PrerollMediaSource.PREROLL_US) }
    }

    @Test
    fun `tracks are selected from the earlier position`() {
        every { image.selectTracks(any(), any(), any(), any(), any()) } answers { arg(4) }

        val position = period.selectTracks(emptyArray(), BooleanArray(0), emptyArray(), BooleanArray(0), TRACK_START_US)

        assertEquals(TRACK_START_US, position)
        verify { image.selectTracks(any(), any(), any(), any(), TRACK_START_US - PrerollMediaSource.PREROLL_US) }
    }

    @Test
    fun `nothing is asked of the image before its start`() {
        every { image.seekToUs(any()) } answers { firstArg() }

        assertEquals(200_000L, period.seekToUs(200_000L))
        verify { image.seekToUs(0L) }
    }

    /** An image that could not go where it was sent says where it went; the player must not be told otherwise. */
    @Test
    fun `a seek the image could not make reports where it went`() {
        every { image.seekToUs(any()) } returns 0L

        assertEquals(0L, period.seekToUs(TRACK_START_US))
    }

    @Test
    fun `the read part of the buffer is kept back to the earlier position`() {
        period.discardBuffer(TRACK_START_US, false)

        verify { image.discardBuffer(TRACK_START_US - PrerollMediaSource.PREROLL_US, false) }
    }

    @Test
    fun `the player hears that the wrapper, not the image, is prepared`() {
        val callback = mockk<MediaPeriod.Callback>(relaxed = true)
        val inner = slot<MediaPeriod.Callback>()
        every { image.prepare(capture(inner), any()) } answers {}
        val prepared = slot<MediaPeriod>()
        every { callback.onPrepared(capture(prepared)) } answers {}

        period.prepare(callback, TRACK_START_US)
        inner.captured.onPrepared(image)

        verify { image.prepare(any(), TRACK_START_US - PrerollMediaSource.PREROLL_US) }
        assertSame(period, prepared.captured)
    }

    private companion object {
        const val TRACK_START_US = 286_000_000L
    }
}
