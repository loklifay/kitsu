package dev.loklifay.kitsu.ui

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Letting go of the player mid-drag: the distance decides, unless the finger flung it. */
class PlayerRevealTest {

    @Test
    fun `a slow release opens only past a quarter of the way`() {
        assertFalse(revealSettlesOpen(fraction = 0.2f, velocityFractionPerSec = 0f, wasOpen = false))
        assertTrue(revealSettlesOpen(fraction = 0.3f, velocityFractionPerSec = 0f, wasOpen = false))
    }

    @Test
    fun `a slow release closes an open player only past a fifth of the way down`() {
        assertTrue(revealSettlesOpen(fraction = 0.85f, velocityFractionPerSec = 0f, wasOpen = true))
        assertFalse(revealSettlesOpen(fraction = 0.75f, velocityFractionPerSec = 0f, wasOpen = true))
    }

    @Test
    fun `a fling wins over the distance in either direction`() {
        assertTrue(revealSettlesOpen(fraction = 0.05f, velocityFractionPerSec = 3f, wasOpen = false))
        assertFalse(revealSettlesOpen(fraction = 0.9f, velocityFractionPerSec = -3f, wasOpen = true))
    }

    @Test
    fun `a release that closes the player keeps its fling instead of starting from rest`() {
        val flung = firstFrameAfterClosing(carried = -FLING_FRACTION_PER_SEC)
        val still = firstFrameAfterClosing(carried = 0f)

        assertTrue(flung < still, "flung $flung, from rest $still")
    }

    @Test
    fun `a carried fling is spent by the one follow it was meant for`() {
        val reveal = PlayerReveal(expanded = true)
        val clock = FrameClock { reveal.fraction }
        reveal.carryVelocity(-FLING_FRACTION_PER_SEC)
        runBlocking(clock) {
            reveal.follow(expanded = false)
            reveal.follow(expanded = true)
        }

        val reopening = clock.fractions.dropWhile { it > 0f }.dropWhile { it == 0f }
        assertEquals(firstFrameAfterOpening(), reopening.first(), 1e-4f)
    }

    private fun firstFrameAfterClosing(carried: Float): Float {
        val reveal = PlayerReveal(expanded = true)
        val clock = FrameClock { reveal.fraction }
        reveal.carryVelocity(carried)
        runBlocking(clock) { reveal.follow(expanded = false) }
        return clock.fractions[1]
    }

    private fun firstFrameAfterOpening(): Float {
        val reveal = PlayerReveal(expanded = false)
        val clock = FrameClock { reveal.fraction }
        runBlocking(clock) { reveal.follow(expanded = true) }
        return clock.fractions[1]
    }

    /** Steps 16 ms a frame and records where the reveal stands after each one. */
    private class FrameClock(private val read: () -> Float) : MonotonicFrameClock {
        val fractions = mutableListOf<Float>()
        private var nanos = 0L

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            nanos += FRAME_NANOS
            return onFrame(nanos).also { fractions += read() }
        }
    }

    private companion object {
        const val FLING_FRACTION_PER_SEC = 4f
        const val FRAME_NANOS = 16_000_000L
    }
}
