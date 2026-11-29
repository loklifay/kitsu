package dev.loklifay.kitsu.domain.service.loudness

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The histogram is what is stored per track, and what an album's gain is gated from. */
class LoudnessHistogramTest {

    private fun measured(block: LoudnessMeter.() -> Unit): LoudnessHistogram =
        LoudnessMeter(RATE, channels = 2).apply(block).histogram

    @Test
    fun `a stored histogram comes back with the same loudness`() {
        val histogram = measured {
            tone(-30.0, seconds = 5)
            tone(-20.0, seconds = 10)
        }

        val decoded = LoudnessHistogram.decode(histogram.encode())

        assertEquals(histogram.blockCount, decoded?.blockCount)
        assertEquals(histogram.integratedLufs(), decoded?.integratedLufs())
        assertArrayEquals(histogram.encode(), decoded?.encode())
    }

    @Test
    fun `bytes that are not a histogram decode to nothing`() {
        assertNull(LoudnessHistogram.decode(byteArrayOf(0x7F, 0x7F, 0x01)))
        assertNull(LoudnessHistogram.decode(byteArrayOf(0x05, 0x02, 0x01)))
    }

    /** Gating the merged blocks is gating the album as one programme, not averaging its tracks. */
    @Test
    fun `merged tracks read like the album played through`() {
        val loud = measured { tone(-20.0, seconds = 30) }
        val quiet = measured { tone(-34.0, seconds = 30) }
        val through = measured {
            tone(-20.0, seconds = 30)
            tone(-34.0, seconds = 30)
        }

        val merged = (loud + quiet).integratedLufs() ?: 0.0
        assertEquals(through.integratedLufs() ?: 0.0, merged, TOLERANCE)
        assertEquals(-20.0, merged, TOLERANCE)
    }

    private companion object {
        const val RATE = 48_000
        const val TOLERANCE = 0.1
    }
}
