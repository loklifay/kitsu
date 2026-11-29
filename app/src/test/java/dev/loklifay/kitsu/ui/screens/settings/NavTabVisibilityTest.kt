package dev.loklifay.kitsu.ui.screens.settings

import dev.loklifay.kitsu.ui.navigation.getOrderedNavItems
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The stored tab order doubles as the visibility, and `getOrderedNavItems` reads an empty list as
 * "show them all". The editor must not write one, or it would offer a state the bar never has.
 */
class NavTabVisibilityTest {

    @Test
    fun `hiding the last visible tab is refused`() {
        assertNull(navTabsAfterToggle(listOf("home"), "home"))
    }

    @Test
    fun `hiding one of several drops just that one`() {
        assertEquals(listOf("library"), navTabsAfterToggle(listOf("home", "library"), "home"))
    }

    @Test
    fun `showing a hidden tab appends it`() {
        assertEquals(listOf("home", "library"), navTabsAfterToggle(listOf("home"), "library"))
    }

    @Test
    fun `switching one off and back on returns the order it started from`() {
        val shown = listOf("home", "library", "albums")
        val hidden = navTabsAfterToggle(shown, "library")

        assertEquals(listOf("home", "albums"), hidden)
        assertEquals(listOf("home", "albums", "library"), hidden?.let { navTabsAfterToggle(it, "library") })
    }

    @Test
    fun `hiding the settings tab is refused`() {
        assertNull(navTabsAfterToggle(listOf("home", "settings"), "settings"))
    }

    @Test
    fun `an order stored without settings still shows it, last`() {
        assertEquals(listOf("home", "library", "settings"), getOrderedNavItems(listOf("home", "library")).map { it.id })
    }

    @Test
    fun `an order naming settings keeps it where it was put`() {
        assertEquals(listOf("settings", "home"), getOrderedNavItems(listOf("settings", "home")).map { it.id })
    }
}
