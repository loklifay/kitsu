package dev.loklifay.kitsu.util

import dev.loklifay.kitsu.domain.model.TrackCue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 44.1 kHz stereo 16-bit: four bytes a frame, 4 096-frame buffers as a FLAC decoder hands them out. */
class DecodeSpanTest {

    private val span = DecodeSpan(startUs = 10_000_000L, endUs = 20_000_000L)

    @Test
    fun `a buffer that straddles the start is cut to the first frame inside`() {
        val timeUs = 9_950_000L

        val cut = requireNotNull(span.cut(timeUs, BUFFER_BYTES, FRAME_BYTES, RATE))

        val skippedFrames = (10_000_000L - timeUs) * RATE / 1_000_000L
        assertEquals(skippedFrames * FRAME_BYTES, cut.offset.toLong())
        assertEquals(BUFFER_BYTES - cut.offset, cut.length)
        assertEquals(0L, cut.timeUs)
    }

    @Test
    fun `a buffer before the span delivers nothing but keeps the decode going`() {
        val cut = requireNotNull(span.cut(5_000_000L, BUFFER_BYTES, FRAME_BYTES, RATE))

        assertEquals(0, cut.length)
    }

    @Test
    fun `a buffer that straddles the end keeps only what lies before it`() {
        val timeUs = 19_950_000L

        val cut = requireNotNull(span.cut(timeUs, BUFFER_BYTES, FRAME_BYTES, RATE))

        assertEquals(0, cut.offset)
        assertEquals((20_000_000L - timeUs) * RATE / 1_000_000L * FRAME_BYTES, cut.length.toLong())
        assertEquals(timeUs - 10_000_000L, cut.timeUs)
    }

    @Test
    fun `a buffer past the end stops the decode`() {
        assertNull(span.cut(20_000_000L, BUFFER_BYTES, FRAME_BYTES, RATE))
    }

    @Test
    fun `a span to the end of the stream never stops it`() {
        val open = DecodeSpan(startUs = 10_000_000L, endUs = null)

        val cut = requireNotNull(open.cut(3_600_000_000L, BUFFER_BYTES, FRAME_BYTES, RATE))

        assertEquals(BUFFER_BYTES, cut.length)
    }

    @Test
    fun `cuts never split a frame`() {
        val cut = requireNotNull(span.cut(9_999_990L, BUFFER_BYTES, FRAME_BYTES, RATE))

        assertEquals(0, cut.offset % FRAME_BYTES)
        assertEquals(0, cut.length % FRAME_BYTES)
    }

    @Test
    fun `a cue track decodes its stretch of the image, a plain track all of it`() {
        val cue = TrackCue(2, 286_000_000L, 563_400_000L, "/a.cue")

        assertEquals(DecodeSpan(286_000_000L, 563_400_000L), DecodeSpan.of(cue))
        assertTrue(DecodeSpan.of(null).isWhole)
    }

    private companion object {
        const val RATE = 44_100
        const val FRAME_BYTES = 4
        const val BUFFER_BYTES = 4_096 * FRAME_BYTES
    }
}
