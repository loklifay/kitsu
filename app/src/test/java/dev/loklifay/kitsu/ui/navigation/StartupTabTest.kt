package dev.loklifay.kitsu.ui.navigation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StartupTabTest {

    @Test
    fun `the chosen tab opens wherever it stands`() {
        assertEquals("library", opened("library", tabs = listOf("home", "library")))
        assertEquals("library", opened("library", tabs = listOf("library", "home")))
        assertEquals("home", opened("home", tabs = listOf("library", "home")))
    }

    @Test
    fun `a hidden tab gives way to the first visible one`() {
        assertEquals("library", opened("home", tabs = listOf("library", "albums")))
    }

    @Test
    fun `the last used tab opens while it is visible`() {
        assertEquals("albums", opened(STARTUP_LAST_USED, lastUsed = "albums", tabs = listOf("library", "albums")))
        assertEquals("library", opened(STARTUP_LAST_USED, lastUsed = "home", tabs = listOf("library", "albums")))
    }

    @Test
    fun `the player opens over the first visible tab`() {
        assertEquals("library", opened(STARTUP_PLAYER, lastUsed = "albums", tabs = listOf("library", "albums")))
    }

    private fun opened(startupScreen: String, lastUsed: String = "home", tabs: List<String>) =
        startupTab(startupScreen, lastUsed, getOrderedNavItems(tabs)).id
}
