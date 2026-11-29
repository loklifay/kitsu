package dev.loklifay.kitsu.service.playback.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The last stage before the samples leave the processing: nothing may reach the rail, not even between
 * samples, nothing else may change, and the audio it holds back must come out whole.
 */
class PeakLimiterTest {

    private val limiter = PeakLimiter().apply { configure(SAMPLE_RATE, 2) }
    private val delay = (PeakLimiter.LOOKAHEAD_SECONDS * SAMPLE_RATE).toInt() + TruePeakDetector.LATENCY

    /** Every frame that comes out, through [PeakLimiter.process] and then [PeakLimiter.drain]. */
    private fun limit(frames: List<DoubleArray>, drain: Boolean = true): List<DoubleArray> {
        val output = mutableListOf<DoubleArray>()
        frames.forEach { frame ->
            val copy = frame.copyOf()
            if (limiter.process(copy)) output += copy
        }
        if (drain) {
            val frame = DoubleArray(2)
            while (limiter.drain(frame)) output += frame.copyOf()
        }
        return output
    }

    private fun steady(level: Double, count: Int) = List(count) { doubleArrayOf(level, level) }

    @Test
    fun `audio under full scale comes out untouched and whole, only later`() {
        val frames = List(1_000) { index -> doubleArrayOf(20_000.0 * sin(index * 0.05), -32_000.0 * sin(index * 0.07)) }

        val handedOnLive = limit(frames, drain = false).size
        val output = limit(emptyList())

        assertEquals(frames.size - delay, handedOnLive)
        assertEquals(delay, output.size)
        limiter.configure(SAMPLE_RATE, 2)
        limit(frames).forEachIndexed { index, frame -> assertArrayEquals(frames[index], frame, 1e-9) }
    }

    @Test
    fun `an overshoot stays under full scale with both channels turned down alike`() {
        val frames = steady(0.0, 100) + listOf(doubleArrayOf(40_000.0, -20_000.0)) + steady(0.0, 100)

        val peak = limit(frames)[100]

        assertTrue(peak[0] <= PeakLimiter.FULL_SCALE + 1e-6)
        assertEquals(PeakLimiter.FULL_SCALE, peak[0], 50.0)
        assertEquals(-0.5, peak[1] / peak[0], 1e-9)
    }

    /** The point of looking ahead: the level is already on its way down when the peak arrives. */
    @Test
    fun `the gain glides down ahead of the peak instead of stepping`() {
        val frames = steady(10_000.0, 1_000) + listOf(doubleArrayOf(40_000.0, 40_000.0)) + steady(10_000.0, 10)

        val output = limit(frames).map { it[0] }

        assertEquals(10_000.0, output[1_000 - delay - 10], 1e-9)
        assertTrue(output[999] < 9_000.0)
        val steps = (1_000 - delay until 1_000).map { abs(output[it] - output[it - 1]) }
        assertTrue(steps.max() < 100.0)
    }

    @Test
    fun `a peak between samples is caught too`() {
        // A quarter-rate sine 45° off its crest: the samples reach 0.85 of full scale, the wave 1.2.
        val sine = List(4_000) { index ->
            val sample = 1.2 * PeakLimiter.FULL_SCALE * sin(PI / 2 * index + PI / 4)
            doubleArrayOf(sample, sample)
        }

        val settled = limit(sine).drop(1_000).dropLast(1_000).maxOf { abs(it[0]) }

        assertEquals(PeakLimiter.FULL_SCALE * 0.707, settled, 300.0)
    }

    @Test
    fun `only a peak the samples hid counts as caught between samples`() {
        val hidden = List(400) { index ->
            val sample = 1.2 * PeakLimiter.FULL_SCALE * sin(PI / 2 * index + PI / 4)
            doubleArrayOf(sample, sample)
        }
        limit(hidden)
        val betweenAfterHidden = limiter.betweenSamples

        limit(steady(0.0, SAMPLE_RATE / 2) + listOf(doubleArrayOf(40_000.0, 0.0)))

        assertEquals(1, betweenAfterHidden)
        assertEquals(2, limiter.engagements)
        assertEquals(1, limiter.betweenSamples)
    }

    @Test
    fun `the gain comes back once the peak has passed`() {
        val frames = listOf(doubleArrayOf(65_534.0, 0.0)) + steady(10_000.0, SAMPLE_RATE / 2)

        val output = limit(frames).map { it[0] }

        assertEquals(5_000.0, output[1], 10.0)
        assertEquals(10_000.0, output.last(), 1.0)
    }

    @Test
    fun `a run of overshoots counts as one catch at its deepest`() {
        limit(listOf(doubleArrayOf(40_000.0, 0.0), doubleArrayOf(65_534.0, 0.0), doubleArrayOf(40_000.0, 0.0)))

        assertEquals(1, limiter.engagements)
        assertEquals(0.5, limiter.deepestGain, 1e-3)
    }

    @Test
    fun `a peak after the gain has recovered is a new catch`() {
        val peak = doubleArrayOf(40_000.0, 0.0)

        limit(listOf(peak) + steady(0.0, SAMPLE_RATE / 2) + listOf(peak))

        assertEquals(2, limiter.engagements)
    }

    @Test
    fun `the counts start over, the gain does not`() {
        limit(listOf(doubleArrayOf(65_534.0, 0.0)) + steady(0.0, delay), drain = false)

        limiter.resetCounts()
        val next = limit(listOf(doubleArrayOf(10_000.0, 0.0))).first { it[0] != 0.0 }

        assertEquals(0, limiter.engagements)
        assertTrue(next[0] < 6_000.0)
    }

    /** A gapless seam drains one stream and goes on with the next: the level must not jump there. */
    @Test
    fun `after a drain the envelope carries on into the next stream`() {
        val loud = steady(60_000.0, 2_000)

        val before = limit(loud).last()[0]
        val after = limit(loud, drain = false).first()[0]

        assertTrue(after < PeakLimiter.FULL_SCALE + 1e-6)
        assertEquals(before, after, 0.02 * before)
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
    }
}
