package dev.loklifay.kitsu.ui.screens.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Reduce motion and the Appearance animations level share one preference pair, and the accessibility
 * switch owns only "off": turning it off must not write "full" over a "minimal" chosen elsewhere.
 */
class AccessibilityMotionSyncTest {

    @Test
    fun `switching reduce motion on turns the animations off`() {
        assertEquals("off", animationsLevelAfterReduceMotion(reduceMotion = true, currentLevel = "full"))
        assertEquals("off", animationsLevelAfterReduceMotion(reduceMotion = true, currentLevel = "minimal"))
    }

    @Test
    fun `switching it back off restores full animations only from off`() {
        assertEquals("full", animationsLevelAfterReduceMotion(reduceMotion = false, currentLevel = "off"))
    }

    @Test
    fun `minimal animations survive the switch going off`() {
        assertNull(animationsLevelAfterReduceMotion(reduceMotion = false, currentLevel = "minimal"))
    }

    @Test
    fun `a level that already agrees is left alone`() {
        assertNull(animationsLevelAfterReduceMotion(reduceMotion = false, currentLevel = "full"))
    }
}
