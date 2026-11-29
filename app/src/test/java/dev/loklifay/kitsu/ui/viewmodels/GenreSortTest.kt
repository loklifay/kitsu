package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.GenreSortMode
import dev.loklifay.kitsu.domain.model.LibrarySort
import dev.loklifay.kitsu.domain.model.SortDirection
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Genres are ordered in Kotlin by their folded key, computed once per genre: SQLite's `NOCASE` folds
 * ASCII only, so Cyrillic and accented names would sort apart from their own capitals.
 */
class GenreSortTest {

    private val genres = listOf(
        GenreWithCount("рок", 3),
        GenreWithCount("Électro", 5),
        GenreWithCount("Ambient", 3),
        GenreWithCount("Джаз", 5),
        GenreWithCount("electronic", 1),
    )

    @Test
    fun `by name, case and accents fold the way a reader expects`() {
        val sorted = genres.sortedByGenreSort(LibrarySort(GenreSortMode.NAME, SortDirection.ASCENDING))

        assertEquals(listOf("Ambient", "Électro", "electronic", "Джаз", "рок"), sorted.map { it.genre })
    }

    @Test
    fun `by count, ties fall back to the name, and descending reverses all of it`() {
        val sorted = genres.sortedByGenreSort(LibrarySort(GenreSortMode.TRACK_COUNT, SortDirection.DESCENDING))

        assertEquals(listOf("Джаз", "Électro", "рок", "Ambient", "electronic"), sorted.map { it.genre })
    }
}
