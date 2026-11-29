package dev.loklifay.kitsu.service.playback.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What a resampler or a DAC will make of the samples, read a few frames late. */
class TruePeakDetectorTest {

    private val detector = TruePeakDetector().apply { configure(2) }

    private fun peaks(frames: List<DoubleArray>): List<Double> = frames.map { detector.push(it) }

    /** A quarter-rate sine sampled 45° off its crest shows only 0.707 of its height in the samples. */
    @Test
    fun `a peak between the samples is read at its real height`() {
        val sine = List(400) { index ->
            val sample = 10_000.0 * sin(PI / 2 * index + PI / 4)
            doubleArrayOf(sample, 0.0)
        }

        val settled = peaks(sine).drop(100)

        assertTrue(sine.maxOf { abs(it[0]) } < 7_100.0)
        assertEquals(10_000.0, settled.max(), 100.0)
    }

    @Test
    fun `a lone sample is read at its own height, latency frames late`() {
        val impulse = List(20) { index -> doubleArrayOf(0.0, if (index == 3) -20_000.0 else 0.0) }

        val read = peaks(impulse)

        assertEquals(20_000.0, read[3 + TruePeakDetector.LATENCY], 1e-9)
        assertTrue(read.take(3 + TruePeakDetector.LATENCY - 1).all { it < 20_000.0 })
    }

    @Test
    fun `a steady level reads as itself`() {
        val read = peaks(List(40) { doubleArrayOf(12_000.0, -12_000.0) })

        assertEquals(12_000.0, read.last(), 1e-6)
    }
}
