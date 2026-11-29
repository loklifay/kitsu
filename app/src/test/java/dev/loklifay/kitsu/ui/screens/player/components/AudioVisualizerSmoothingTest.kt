package dev.loklifay.kitsu.ui.screens.player.components

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The decay tail is a pure step, not applied inside `remember` where Compose may replay it as a side
 * effect; the meter snaps up and only eases down.
 */
class AudioVisualizerSmoothingTest {

    @Test
    fun `the same step twice over gives the same levels`() {
        val previous = floatArrayOf(0.8f, 0.4f, 0f)
        val fft = floatArrayOf(0f, 0f, 0f)

        val once = smoothLevels(previous, fft, SENSITIVITY, SMOOTHNESS)
        val twice = smoothLevels(previous, fft, SENSITIVITY, SMOOTHNESS)

        assertArrayEquals(once, twice, TOLERANCE)
        assertArrayEquals(floatArrayOf(0.8f, 0.4f, 0f), previous, TOLERANCE)
    }

    @Test
    fun `a louder band arrives at once`() {
        val levels = smoothLevels(floatArrayOf(0.1f), floatArrayOf(0.6f), SENSITIVITY, SMOOTHNESS)

        assertEquals(0.6f, levels[0], TOLERANCE)
    }

    @Test
    fun `a quieter band falls by the share smoothness leaves`() {
        // smoothness 70 leaves 30% of the gap to be closed each step.
        val levels = smoothLevels(floatArrayOf(1f), floatArrayOf(0f), SENSITIVITY, SMOOTHNESS)

        assertEquals(0.7f, levels[0], TOLERANCE)
    }

    @Test
    fun `three short steps fall as far as one long one`() {
        var levels = floatArrayOf(1f)
        repeat(3) { levels = smoothLevels(levels, floatArrayOf(0f), SENSITIVITY, SMOOTHNESS, stepShare = 1f / 3) }

        assertEquals(0.7f, levels[0], TOLERANCE)
    }

    @Test
    fun `no smoothing means no tail at all`() {
        val levels = smoothLevels(floatArrayOf(1f), floatArrayOf(0f), SENSITIVITY, smoothness = 0)

        assertEquals(0f, levels[0], TOLERANCE)
    }

    @Test
    fun `full smoothing still lets the meter come down`() {
        val levels = smoothLevels(floatArrayOf(1f), floatArrayOf(0f), SENSITIVITY, smoothness = 100)

        assertTrue(levels[0] < 1f, "a band that never falls is a stuck meter")
    }

    @Test
    fun `gain lifts a quiet band but never past the top`() {
        val lifted = smoothLevels(FloatArray(1), floatArrayOf(0.2f), sensitivity = 100, smoothness = SMOOTHNESS)
        val clipped = smoothLevels(FloatArray(1), floatArrayOf(0.9f), sensitivity = 100, smoothness = SMOOTHNESS)

        assertEquals(0.4f, lifted[0], TOLERANCE)
        assertEquals(1f, clipped[0], TOLERANCE)
    }

    @Test
    fun `a band the previous frame did not cover starts from silence`() {
        val levels = smoothLevels(floatArrayOf(0.5f), floatArrayOf(0f, 0f), SENSITIVITY, SMOOTHNESS)

        assertEquals(2, levels.size)
        assertEquals(0f, levels[1], TOLERANCE)
    }

    private companion object {
        const val SENSITIVITY = 50
        const val SMOOTHNESS = 70
        const val TOLERANCE = 0.0001f
    }
}
