package dev.loklifay.kitsu.ui.screens.home

import dev.loklifay.kitsu.data.datastore.HomePreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * «Выше / Ниже» on a Home section swaps it with the nearest *shown* neighbour: most sections are
 * off by default, and stepping past a hidden one would make the move look like it did nothing.
 */
class HomeSectionOrderTest {

    private val prefs = HomePreferences(recentlyPlayed = false, mostPlayed = false)

    @Test
    fun `a section moves past hidden ones to the next shown section`() {
        val stored = listOf("continue_playback", "recently_played", "most_played", "recently_added")

        val moved = movedHomeSection(stored, prefs, HomeSection.RECENTLY_ADDED, step = -1)

        assertEquals(
            listOf("recently_added", "recently_played", "most_played", "continue_playback"),
            moved?.take(4),
        )
    }

    @Test
    fun `the first shown section cannot move up`() {
        val stored = listOf("continue_playback", "recently_added")

        assertNull(movedHomeSection(stored, prefs, HomeSection.CONTINUE_PLAYBACK, step = -1))
    }

    @Test
    fun `a section the stored order does not know joins at the bottom`() {
        val ordered = orderedHomeSections(listOf("radio", "stats", "not_a_section", "radio"))

        assertEquals(listOf(HomeSection.RADIO, HomeSection.STATS), ordered.take(2))
        assertEquals(HomeSection.entries.size, ordered.size)
        assertEquals(HomeSection.entries.toSet(), ordered.toSet())
    }
}
