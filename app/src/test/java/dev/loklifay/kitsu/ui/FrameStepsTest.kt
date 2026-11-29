package dev.loklifay.kitsu.ui

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The perpetual animations share one cadence, so on a 120 Hz panel they redraw on the same 60 frames. */
class FrameStepsTest {

    @AfterEach
    fun forgetSteps() = FrameSteps.reset()

    @Test
    fun `a 120 Hz panel steps on every other frame`() {
        val steps = frames(hz = 120, count = 120).count { FrameSteps.isStep(it) }

        assertEquals(60, steps)
    }

    @Test
    fun `a 60 Hz panel steps on every frame`() {
        val steps = frames(hz = 60, count = 60).count { FrameSteps.isStep(it) }

        assertEquals(60, steps)
    }

    @Test
    fun `everyone asking in one frame gets the same answer`() {
        frames(hz = 120, count = 120).forEach { frame ->
            val marquee = FrameSteps.isStep(frame)
            val haze = FrameSteps.isStep(frame)
            assertEquals(marquee, haze)
        }
    }

    @Test
    fun `a slower caller only ever steps on the shared frames`() {
        val shared = mutableSetOf<Long>()
        val haze = mutableListOf<Long>()
        var pending = 0L
        var last = 0L
        frames(hz = 120, count = 240).forEach { frame ->
            if (FrameSteps.isStep(frame)) shared += frame
            if (last != 0L) pending += frame - last
            last = frame
            if (pending >= HAZE_STEP_NANOS && FrameSteps.isStep(frame)) {
                haze += frame
                pending = 0L
            }
        }

        assertTrue(shared.containsAll(haze))
        // The first frame has no delta behind it, so two seconds hold one step short of 60.
        assertEquals(59, haze.size)
    }

    private fun frames(hz: Int, count: Int): List<Long> = List(count) { START_NANOS + it * 1_000_000_000L / hz }

    private companion object {
        const val START_NANOS = 5_000_000_000L
        const val HAZE_STEP_NANOS = 30_000_000L
    }
}
