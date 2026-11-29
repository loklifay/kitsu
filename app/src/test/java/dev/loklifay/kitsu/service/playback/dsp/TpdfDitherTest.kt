package dev.loklifay.kitsu.service.playback.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** How the processed signal becomes 16 bits again: rounded under noise that has nothing to do with it. */
class TpdfDitherTest {

    private val dither = TpdfDither()

    @Test
    fun `a whole step stays within one step of itself`() {
        val output = List(SAMPLES) { dither.quantize(1_000.0, 0).toInt() }

        assertTrue(output.all { it in 999..1_001 })
    }

    /** Triangular noise of ±1 step plus the rounding is a quarter of a step squared, whatever the input. */
    @Test
    fun `the noise floor is half a step RMS`() {
        val power = List(SAMPLES) { dither.quantize(0.0, 0).toDouble().let { it * it } }.average()

        assertEquals(0.25, power, 0.01)
    }

    @Test
    fun `a fraction of a step survives as the average`() {
        val output = List(SAMPLES) { dither.quantize(0.3, 0).toDouble() }

        assertEquals(0.3, output.average(), 0.01)
    }

    /** Plain rounding turns this sine into silence, an error that is the sine itself, upside down. */
    @Test
    fun `the error does not follow the signal`() {
        val signal = List(SAMPLES) { 0.4 * sin(2 * PI * it / 480) }

        val correlation = signal.map { it * (dither.quantize(it, 0) - it) }.average()

        assertEquals(0.0, correlation, 0.005)
    }

    @Test
    fun `full scale stays on the rails instead of wrapping`() {
        repeat(SAMPLES) {
            assertTrue(dither.quantize(Short.MAX_VALUE.toDouble(), 0) >= Short.MAX_VALUE - 1)
            assertTrue(dither.quantize(Short.MIN_VALUE.toDouble(), 0) <= Short.MIN_VALUE + 1)
        }
    }

    /** The point of shaping: less noise from 2 to 5 kHz, paid for above 15 kHz where the ear barely hears. */
    @Test
    fun `shaping moves the noise out of the band the ear hears best`() {
        val plain = noiseSpectrum(shaping = false)
        val shaped = noiseSpectrum(shaping = true)

        assertTrue(shaped.midBandDb < plain.midBandDb - 10, "mid band ${shaped.midBandDb} vs ${plain.midBandDb}")
        assertTrue(shaped.topBandDb > plain.topBandDb, "top band ${shaped.topBandDb} vs ${plain.topBandDb}")
    }

    @Test
    fun `shaped noise never strays past the headroom it asks for`() {
        dither.configure(44_100, 1, shaping = true)
        val signal = List(SAMPLES) { 20_000 * sin(2 * PI * it / 97.3) + 0.37 }

        val widest = signal.maxOf { abs(dither.quantize(it, 0) - it) }

        assertTrue(dither.isShaping)
        assertTrue(widest <= dither.headroom, "$widest > ${dither.headroom}")
        assertTrue(dither.headroom < 100.0)
    }

    @Test
    fun `a rate without a filter of its own dithers plain and needs no headroom`() {
        dither.configure(96_000, 2, shaping = true)

        assertFalse(dither.isShaping)
        assertEquals(0.0, dither.headroom)
    }

    @Test
    fun `a second of digital silence turns the dither off`() {
        dither.configure(RATE, 1, shaping = true)

        val first = List(RATE) { silentFrame() }
        val after = List(1_000) { silentFrame() }

        assertTrue(first.any { it != 0 })
        assertTrue(after.all { it == 0 })
    }

    @Test
    fun `the first sound after silence is dithered at once`() {
        dither.configure(RATE, 1, shaping = false)
        repeat(RATE) { silentFrame() }

        val output = List(SAMPLES) {
            dither.startFrame(silent = false)
            dither.quantize(0.3, 0).toDouble()
        }

        assertEquals(0.3, output.average(), 0.01)
    }

    private fun silentFrame(): Int {
        dither.startFrame(silent = true)
        return dither.quantize(0.0, 0).toInt()
    }

    private class Spectrum(val midBandDb: Double, val topBandDb: Double)

    private fun noiseSpectrum(shaping: Boolean): Spectrum {
        val quantizer = TpdfDither().apply { configure(44_100, 1, shaping) }
        val error = DoubleArray(SAMPLES) { quantizer.quantize(0.25, 0) - 0.25 }
        fun bandDb(range: IntProgression) = 10 * log10(range.map { goertzelPower(error, it, 44_100) }.average())
        return Spectrum(midBandDb = bandDb(2_000..5_000 step 250), topBandDb = bandDb(18_000..20_000 step 250))
    }

    private fun goertzelPower(samples: DoubleArray, frequency: Int, sampleRate: Int): Double {
        val coefficient = 2 * cos(2 * PI * frequency / sampleRate)
        var previous = 0.0
        var older = 0.0
        for (sample in samples) {
            val current = sample + coefficient * previous - older
            older = previous
            previous = current
        }
        return (previous * previous + older * older - coefficient * previous * older) / samples.size
    }

    private companion object {
        const val SAMPLES = 100_000
        const val RATE = 48_000
    }
}
