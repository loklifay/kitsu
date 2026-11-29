package dev.loklifay.kitsu.ui.screens.player.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The title steps on elapsed time, not pixels per `delay(16)`, which would tie its speed to a 60 Hz
 * panel, and the offset stays inside one segment whatever gap the frame clock returns after a pause.
 */
class MarqueeOffsetTest {

    @Test
    fun `the distance follows elapsed time, not the number of frames`() {
        val oneLongFrame = marqueeOffset(0f, SPEED, MILLIS_16, SEGMENT)
        val twoShortFrames = marqueeOffset(marqueeOffset(0f, SPEED, MILLIS_8, SEGMENT), SPEED, MILLIS_8, SEGMENT)

        assertEquals(oneLongFrame, twoShortFrames, TOLERANCE)
        assertEquals(-SPEED * 0.016f, oneLongFrame, TOLERANCE)
    }

    @Test
    fun `a step short of the segment does not wrap`() {
        // 80 ms at 100 px/s is 8 px, on top of the pixel already scrolled.
        assertEquals(-9f, marqueeOffset(-1f, SPEED, MILLIS_16 * 5, SEGMENT), TOLERANCE)
    }

    @Test
    fun `a long gap wraps instead of running away`() {
        val afterOneSecond = marqueeOffset(0f, SPEED, NANOS_PER_SECOND, SEGMENT)

        assertTrue(afterOneSecond > -SEGMENT && afterOneSecond <= 0f, "$afterOneSecond left the segment")
        // -100 px of travel is -10 px into the fourth repetition of a 30 px segment.
        assertEquals(-10f, afterOneSecond, TOLERANCE)
    }

    @Test
    fun `many frames never leave the segment`() {
        var offset = 0f
        repeat(600) { offset = marqueeOffset(offset, SPEED, MILLIS_16, SEGMENT) }

        assertTrue(offset > -SEGMENT && offset <= 0f, "$offset left the segment")
    }

    @Test
    fun `nothing measured yet leaves the offset alone`() {
        assertEquals(-4f, marqueeOffset(-4f, SPEED, MILLIS_16, segmentWidth = 0f), TOLERANCE)
    }

    private companion object {
        const val SPEED = 100f
        const val SEGMENT = 30f
        const val MILLIS_8 = 8_000_000L
        const val MILLIS_16 = 16_000_000L
        const val NANOS_PER_SECOND = 1_000_000_000L
        const val TOLERANCE = 0.001f
    }
}
