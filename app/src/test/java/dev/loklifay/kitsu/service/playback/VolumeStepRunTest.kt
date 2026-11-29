package dev.loklifay.kitsu.service.playback

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * A headset with no media keys says only "the volume moved". Two quick steps are a gesture; one
 * step, or a volume being turned through three and more, must stay a volume change.
 */
class VolumeStepRunTest {

    private val run = VolumeStepRun()

    @Test
    fun `two steps up, two down and a step each way are the three gestures`() {
        run.onStep(+1, previous = 8)
        run.onStep(+1, previous = 9)
        assertEquals(VolumeGesture.UP_UP, run.finish())

        run.onStep(-1, previous = 8)
        run.onStep(-1, previous = 7)
        assertEquals(VolumeGesture.DOWN_DOWN, run.finish())

        run.onStep(-1, previous = 8)
        run.onStep(+1, previous = 7)
        assertEquals(VolumeGesture.MIXED, run.finish())
    }

    @Test
    fun `a single step or a volume turned further is no gesture`() {
        run.onStep(+1, previous = 8)
        assertNull(run.finish())

        repeat(3) { run.onStep(+1, previous = 8 + it) }
        assertNull(run.finish())
    }

    @Test
    fun `the volume to put back is where the run started`() {
        run.onStep(+1, previous = 8)
        run.onStep(+1, previous = 9)

        assertEquals(8, run.volumeBefore)
    }

    @Test
    fun `a finished run starts the next one clean`() {
        run.onStep(+1, previous = 8)
        run.finish()

        run.onStep(-1, previous = 5)
        run.onStep(-1, previous = 4)

        assertEquals(VolumeGesture.DOWN_DOWN, run.finish())
        assertEquals(5, run.volumeBefore)
    }

    /** A held key: a repeat delay, then steps at a steady rate. */
    private fun holdSteps(direction: Int) {
        listOf(0L, 500L, 650L, 800L, 950L).forEachIndexed { i, at ->
            run.onStep(direction, previous = 8 + i * direction, atMs = at)
        }
    }

    @Test
    fun `a steady train of steps is a hold when that direction has an action`() {
        holdSteps(+1)
        assertEquals(VolumeGesture.HOLD_UP, run.finish(holdUp = true))

        holdSteps(-1)
        assertEquals(VolumeGesture.HOLD_DOWN, run.finish(holdDown = true))
        assertEquals(8, run.volumeBefore)
    }

    @Test
    fun `a hold with no action stays a volume change`() {
        holdSteps(+1)
        assertNull(run.finish(holdUp = false, holdDown = true))
    }

    @Test
    fun `irregular presses are someone turning the volume, not a hold`() {
        listOf(0L, 200L, 250L, 700L, 750L).forEachIndexed { i, at -> run.onStep(+1, 8 + i, at) }
        assertNull(run.finish(holdUp = true))

        listOf(0L, 150L, 300L).forEachIndexed { i, at -> run.onStep(+1, 8 + i, at) }
        assertNull(run.finish(holdUp = true))
    }

    @Test
    fun `two quick steps stay a click gesture even with holds on`() {
        run.onStep(+1, previous = 8, atMs = 0L)
        run.onStep(+1, previous = 9, atMs = 150L)

        assertEquals(VolumeGesture.UP_UP, run.finish(holdUp = true, holdDown = true))
    }
}
