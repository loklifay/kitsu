package dev.loklifay.kitsu.domain.service.trim

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Ten peaks over a second, 100 ms each, with a pause at 400–500 ms. */
class TrimPeaksTest {

    private val peaks = TrimPeaks(floatArrayOf(0f, 0.01f, 0.5f, 0.8f, 0.02f, 0.6f, 0.9f, 0.7f, 0.3f, 0f), 1_000)

    @Test
    fun `an edge near a pause snaps into the middle of it`() {
        assertEquals(450L, peaks.quietNear(530, windowMs = 200))
    }

    @Test
    fun `an edge in the middle of the music stays put`() {
        assertNull(peaks.quietNear(650, windowMs = 100))
    }
}
