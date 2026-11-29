package dev.loklifay.kitsu.domain.service.trim

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Ten peaks over ten seconds, one a second. The output's waveform is the source's over what the plan
 * keeps, normalised again: its loudest moment may have been among what was cut.
 */
class TrimmedWaveformTest {

    private val peaks = floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f, 1f, 0.5f, 0.2f, 0.2f, 0.1f, 0.05f)

    @Test
    fun `keeping the first half keeps its shape`() {
        val waveform = trimmedWaveform(peaks, SOURCE_US, TrimPlan.of(SOURCE_US, 0, 5_000_000), barCount = 5)

        assertArrayEquals(floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f, 1f), waveform, TOLERANCE)
    }

    @Test
    fun `a cut-away peak no longer sets the scale`() {
        val waveform = trimmedWaveform(peaks, SOURCE_US, TrimPlan.of(SOURCE_US, 5_000_000, SOURCE_US), barCount = 5)

        assertArrayEquals(floatArrayOf(1f, 0.4f, 0.4f, 0.2f, 0.1f), waveform, TOLERANCE)
    }

    @Test
    fun `a cut from the middle joins the pieces either side`() {
        val plan = TrimPlan.of(SOURCE_US, 0, SOURCE_US, cuts = listOf(2_000_000L..8_000_000L))

        val waveform = trimmedWaveform(peaks, SOURCE_US, plan, barCount = 4)

        assertArrayEquals(floatArrayOf(0.5f, 1f, 0.5f, 0.25f), waveform, TOLERANCE)
    }

    @Test
    fun `more bars than the source had repeat its levels`() {
        val waveform = trimmedWaveform(peaks, SOURCE_US, TrimPlan.of(SOURCE_US, 0, 2_000_000), barCount = 4)

        assertArrayEquals(floatArrayOf(0.5f, 0.5f, 1f, 1f), waveform, TOLERANCE)
    }

    @Test
    fun `the output always has the bar count asked for`() {
        val waveform = trimmedWaveform(peaks, SOURCE_US, TrimPlan.of(SOURCE_US, 1_300_000, 7_700_000), barCount = 200)

        assertEquals(200, waveform?.size)
    }

    @Test
    fun `no source waveform, no guess`() {
        assertNull(trimmedWaveform(FloatArray(0), SOURCE_US, TrimPlan.of(SOURCE_US, 0, SOURCE_US), barCount = 5))
    }

    private companion object {
        const val SOURCE_US = 10_000_000L
        const val TOLERANCE = 0.0001f
    }
}
