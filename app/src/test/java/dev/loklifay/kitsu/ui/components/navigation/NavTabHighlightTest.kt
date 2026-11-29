package dev.loklifay.kitsu.ui.components.navigation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NavTabHighlightTest {

    @Test
    fun `stored keys read back as their style`() {
        assertEquals(NavTabHighlight.BRIGHTNESS, NavTabHighlight.fromKey(NavTabHighlight.BRIGHTNESS_KEY))
        assertEquals(NavTabHighlight.PILL, NavTabHighlight.fromKey(NavTabHighlight.PILL_KEY))
    }

    @Test
    fun `an unknown key falls back to brightness`() {
        assertEquals(NavTabHighlight.BRIGHTNESS, NavTabHighlight.fromKey("glow"))
    }
}
