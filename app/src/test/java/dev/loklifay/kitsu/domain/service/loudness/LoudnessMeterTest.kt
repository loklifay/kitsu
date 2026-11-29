package dev.loklifay.kitsu.domain.service.loudness

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The stereo cases of EBU Tech 3341, which a meter must read within ±0.1 LU: a 1 kHz tone at a
 * known level, alone and between quieter passages that the gates have to drop.
 */
class LoudnessMeterTest {

    private fun measure(sampleRate: Int = RATE, block: LoudnessMeter.() -> Unit): Double? =
        LoudnessMeter(sampleRate, channels = 2).apply(block).histogram.integratedLufs()

    @Test
    fun `a tone at -23 dBFS reads -23 LUFS`() {
        assertEquals(-23.0, measure { tone(-23.0, seconds = 20) } ?: 0.0, TOLERANCE)
    }

    @Test
    fun `a tone at -33 dBFS reads -33 LUFS`() {
        assertEquals(-33.0, measure { tone(-33.0, seconds = 20) } ?: 0.0, TOLERANCE)
    }

    @Test
    fun `quieter passages more than 10 LU down are gated out`() {
        val lufs = measure {
            tone(-36.0, seconds = 10)
            tone(-23.0, seconds = 60)
            tone(-36.0, seconds = 10)
        }

        assertEquals(-23.0, lufs ?: 0.0, TOLERANCE)
    }

    @Test
    fun `passages under the absolute gate are dropped as well`() {
        val lufs = measure {
            tone(-72.0, seconds = 10)
            tone(-36.0, seconds = 10)
            tone(-23.0, seconds = 60)
            tone(-36.0, seconds = 10)
            tone(-72.0, seconds = 10)
        }

        assertEquals(-23.0, lufs ?: 0.0, TOLERANCE)
    }

    @Test
    fun `the weighting follows the sample rate`() {
        val lufs = measure(sampleRate = CD_RATE) { tone(-23.0, seconds = 20, sampleRate = CD_RATE) }

        assertEquals(-23.0, lufs ?: 0.0, TOLERANCE)
    }

    @Test
    fun `silence has no loudness`() {
        assertNull(measure { repeat(RATE * 2 * 5) { add(0f) } })
    }

    @Test
    fun `the peak is the true peak, between the samples too`() {
        val meter = LoudnessMeter(RATE, channels = 2)
        repeat(400) { index ->
            meter.add(0f)
            meter.add((0.9 * minOf(index / 100.0, 1.0) * sin(PI / 2 * index + PI / 4)).toFloat())
        }

        assertEquals(0.9f, meter.peak, 0.009f)
    }

    /** The coefficients BS.1770-4 prints for 48 kHz. */
    @Test
    fun `at 48 kHz the filters are the standard's`() {
        val filter = KWeightingFilter(RATE)

        assertEquals(1.53512485958697, filter.shelf.b0, COEFFICIENT_TOLERANCE)
        assertEquals(-2.69169618940638, filter.shelf.b1, COEFFICIENT_TOLERANCE)
        assertEquals(1.19839281085285, filter.shelf.b2, COEFFICIENT_TOLERANCE)
        assertEquals(-1.69065929318241, filter.shelf.a1, COEFFICIENT_TOLERANCE)
        assertEquals(0.73248077421585, filter.shelf.a2, COEFFICIENT_TOLERANCE)
        assertEquals(-1.99004745483398, filter.highPass.a1, COEFFICIENT_TOLERANCE)
        assertEquals(0.99007225036621, filter.highPass.a2, COEFFICIENT_TOLERANCE)
    }

    private companion object {
        const val RATE = 48_000
        const val CD_RATE = 44_100
        const val TOLERANCE = 0.1
        const val COEFFICIENT_TOLERANCE = 1e-6
    }
}

private const val TONE_HZ = 1_000.0

/** A 1 kHz sine at [dbfs] in both channels; the tests of the loudness package share it. */
internal fun LoudnessMeter.tone(dbfs: Double, seconds: Int, sampleRate: Int = 48_000) {
    val amplitude = 10.0.pow(dbfs / 20.0)
    repeat(sampleRate * seconds) { frame ->
        val sample = (amplitude * sin(2 * PI * TONE_HZ * frame / sampleRate)).toFloat()
        add(sample)
        add(sample)
    }
}
