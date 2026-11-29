package dev.loklifay.kitsu.ui.screens.player.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The haze steps from the real frame delta, so a second of flow is the same at any refresh rate; a
 * pause eases to rest and the bass never reverses the flow.
 */
class AmbientMotionTest {

    @Test
    fun `playing brings the flow up to its resting speed`() {
        val motion = run(AmbientMotion(time = 0f), seconds = 3f, playing = true, bass = 0f)

        assertEquals(1f, motion.speed, SETTLED_TOLERANCE)
        assertEquals(0f, motion.glow, TOLERANCE)
    }

    @Test
    fun `a pause eases the flow to a standstill`() {
        val moving = run(AmbientMotion(time = 0f), seconds = 3f, playing = true, bass = 0f)

        val halfway = moving.advance(STEP, playing = false, bass = 0f)
        val stopped = run(moving, seconds = 3f, playing = false, bass = 0f)

        assertTrue(halfway.speed in 0.01f..0.99f, "a pause should ease out, not cut: ${halfway.speed}")
        assertTrue(stopped.settled)
    }

    @Test
    fun `the bass hurries the flow and lights it up`() {
        val calm = run(AmbientMotion(time = 0f), seconds = 3f, playing = true, bass = 0f)
        val loud = run(AmbientMotion(time = 0f), seconds = 3f, playing = true, bass = 1f)

        assertTrue(loud.speed > calm.speed)
        assertTrue(loud.time > calm.time)
        assertEquals(1f, loud.glow, SETTLED_TOLERANCE)
    }

    @Test
    fun `the bass means nothing while paused`() {
        val motion = run(AmbientMotion(time = 0f), seconds = 3f, playing = false, bass = 1f)

        assertTrue(motion.settled)
    }

    @Test
    fun `time never runs backwards`() {
        var motion = AmbientMotion(time = 5f, speed = 2f, glow = 1f)
        repeat(100) { step ->
            val next = motion.advance(STEP, playing = step % 20 < 10, bass = if (step % 3 == 0) 1f else 0f)
            assertTrue(next.time >= motion.time)
            motion = next
        }
    }

    @Test
    fun `the flow does not depend on the frame rate`() {
        val coarse = run(AmbientMotion(time = 0f), seconds = 0.5f, playing = true, bass = 0.8f, step = 0.1f)
        val fine = run(AmbientMotion(time = 0f), seconds = 0.5f, playing = true, bass = 0.8f, step = 0.025f)
        val coarseLater = run(coarse, seconds = 2.5f, playing = true, bass = 0.8f, step = 0.1f)
        val fineLater = run(fine, seconds = 2.5f, playing = true, bass = 0.8f, step = 0.025f)

        assertEquals(coarse.glow, fine.glow, TOLERANCE)
        assertEquals(coarseLater.speed, fineLater.speed, SETTLED_TOLERANCE)
        assertEquals(coarseLater.time, fineLater.time, 0.05f)
    }

    @Test
    fun `pace scales the whole flow, the bass included`() {
        val designed = run(AmbientMotion(time = 0f), seconds = 3f, playing = true, bass = 0.5f)
        val doubled = run(AmbientMotion(time = 0f), seconds = 3f, playing = true, bass = 0.5f, pace = 2f)

        assertEquals(designed.speed * 2f, doubled.speed, SETTLED_TOLERANCE)
        assertEquals(designed.glow, doubled.glow, TOLERANCE)
    }

    @Test
    fun `a fast pace still comes to rest on pause`() {
        val moving = run(AmbientMotion(time = 0f), seconds = 3f, playing = true, bass = 0f, pace = 2f)

        assertTrue(run(moving, seconds = 3f, playing = false, bass = 0f, pace = 2f).settled)
    }

    private fun run(
        start: AmbientMotion,
        seconds: Float,
        playing: Boolean,
        bass: Float,
        step: Float = STEP,
        pace: Float = 1f,
    ): AmbientMotion {
        var motion = start
        repeat((seconds / step).toInt()) { motion = motion.advance(step, playing, bass, pace) }
        return motion
    }

    private companion object {
        const val STEP = 1f / 30f
        const val TOLERANCE = 0.0001f
        const val SETTLED_TOLERANCE = 0.001f
    }
}
