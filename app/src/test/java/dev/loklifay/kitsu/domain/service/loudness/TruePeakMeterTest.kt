package dev.loklifay.kitsu.domain.service.loudness

import dev.loklifay.kitsu.service.playback.dsp.TruePeakDetector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A file's peak as a resampler or a DAC will meet it, oversampled as far as its sample rate needs. */
class TruePeakMeterTest {

    private fun measure(sampleRate: Int, frames: List<FloatArray>): Float {
        val meter = TruePeakMeter(sampleRate, channels = 2)
        frames.forEach { frame -> frame.forEach(meter::add) }
        return meter.peak
    }

    /**
     * A quarter-rate sine sampled 45° off its crest shows only 0.707 of its height in the samples. It fades
     * in: a sine switched on at full height overshoots for real, and a true-peak reader rightly says so.
     */
    private fun offCrestSine(): List<FloatArray> = List(400) { index ->
        val fade = minOf(index / 100.0, 1.0)
        floatArrayOf(0f, (0.9 * fade * sin(PI / 2 * index + PI / 4)).toFloat())
    }

    @Test
    fun `a peak between the samples is read at its real height`() {
        assertEquals(0.9f, measure(44_100, offCrestSine()), 0.009f)
    }

    @Test
    fun `at 96 kHz the midpoint alone still finds it`() {
        assertEquals(0.9f, measure(96_000, offCrestSine()), 0.009f)
    }

    @Test
    fun `at 192 kHz only the samples count`() {
        assertEquals(0.636f, measure(192_000, offCrestSine()), 0.001f)
    }

    @Test
    fun `a lone sample is read at its own height in either direction`() {
        val impulse = List(30) { index -> floatArrayOf(if (index == 10) -0.8f else 0f, 0f) }

        assertEquals(0.8f, measure(48_000, impulse))
    }

    @Test
    fun `a decoder's overs above full scale are kept`() {
        val over = List(30) { index -> floatArrayOf(0f, if (index == 10) 1.2f else 0f) }

        assertTrue(measure(48_000, over) >= 1.2f)
    }

    /** Skipping windows too quiet to matter must not change the answer: the playback detector skips nothing. */
    @Test
    fun `skipping quiet windows finds what interpolating every gap finds`() {
        val random = Random(7)
        val music = List(20_000) { index ->
            val swell = if (index % 5_000 < 50) 0.95 else 0.3
            FloatArray(2) { (swell * sin(index * 0.9 + it) + 0.05 * random.nextDouble(-1.0, 1.0)).toFloat() }
        }
        val detector = TruePeakDetector().apply { configure(2) }
        val silence = List(TruePeakDetector.LATENCY + 1) { FloatArray(2) }
        val expected = (music + silence).maxOf { frame ->
            detector.push(DoubleArray(2) { frame[it].toDouble() })
        }

        val measured = measure(44_100, music + silence)

        assertTrue(expected > music.maxOf { frame -> frame.maxOf { abs(it) } })
        assertEquals(expected.toFloat(), measured, 1e-6f)
    }
}
