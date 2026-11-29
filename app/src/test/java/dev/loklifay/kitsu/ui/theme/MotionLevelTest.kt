package dev.loklifay.kitsu.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * "Minimal" must not behave like "full": a user who picks minimal gets no slides and bounces.
 * Each level has to change what a transition becomes.
 */
class MotionLevelTest {

    private val slideIn = slideInVertically { it } + fadeIn()
    private val slideOut = slideOutVertically { it } + fadeOut()

    @Test
    fun `stored keys read back as their level and anything else as full`() {
        assertEquals(MotionLevel.MINIMAL, MotionLevel.fromKey("minimal"))
        assertEquals(MotionLevel.OFF, MotionLevel.fromKey("off"))
        assertEquals(MotionLevel.FULL, MotionLevel.fromKey("full"))
        assertEquals(MotionLevel.FULL, MotionLevel.fromKey("dramatic"))
        assertEquals(MotionLevel.FULL, MotionLevel.fromKey(null))
    }

    @Test
    fun `full keeps the transition as designed`() {
        assertSame(slideIn, MotionLevel.FULL.enter(slideIn))
        assertSame(slideOut, MotionLevel.FULL.exit(slideOut))
    }

    @Test
    fun `minimal swaps a slide for a plain fade`() {
        val enter = MotionLevel.MINIMAL.enter(slideIn)
        val exit = MotionLevel.MINIMAL.exit(slideOut)

        assertEquals(fadeIn(tween(MotionLevel.MINIMAL_FADE_MS)), enter)
        assertEquals(fadeOut(tween(MotionLevel.MINIMAL_FADE_MS)), exit)
        assertNotEquals(EnterTransition.None, enter)
    }

    @Test
    fun `off moves nothing and snaps values`() {
        assertEquals(EnterTransition.None, MotionLevel.OFF.enter(slideIn))
        assertEquals(ExitTransition.None, MotionLevel.OFF.exit(slideOut))
        assertTrue(MotionLevel.OFF.spec(spring<Float>()) is SnapSpec)
    }

    @Test
    fun `only full decorates`() {
        assertTrue(MotionLevel.FULL.decorates)
        assertFalse(MotionLevel.MINIMAL.decorates)
        assertFalse(MotionLevel.OFF.decorates)
    }
}
