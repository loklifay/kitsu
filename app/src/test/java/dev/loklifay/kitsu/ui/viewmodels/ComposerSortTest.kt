package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.ComposerSortMode
import dev.loklifay.kitsu.domain.model.LibrarySort
import dev.loklifay.kitsu.domain.model.SortDirection
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ComposerSortTest {

    private val composers = listOf(
        ComposerWithCount("Johann Sebastian Bach", sortName = "Bach, Johann Sebastian", trackCount = 3),
        ComposerWithCount("Charles Gounod", sortName = "Gounod, Charles", trackCount = 1),
        ComposerWithCount("Mozart", sortName = null, trackCount = 3),
    )

    @Test
    fun `by name descending, the repository's order is reversed`() {
        val sorted = composers.sortedByComposerSort(LibrarySort(ComposerSortMode.NAME, SortDirection.DESCENDING))

        assertEquals(listOf("Mozart", "Charles Gounod", "Johann Sebastian Bach"), sorted.map { it.name })
    }

    @Test
    fun `by count, ties keep the name order`() {
        val sorted = composers.sortedByComposerSort(LibrarySort(ComposerSortMode.TRACK_COUNT, SortDirection.ASCENDING))

        assertEquals(listOf("Charles Gounod", "Johann Sebastian Bach", "Mozart"), sorted.map { it.name })
    }
}
