package dev.loklifay.kitsu.ui.screens.search.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The highlighted part of a result is where the query matched, with the folding search itself uses. */
class MatchHighlightTest {

    @Test
    fun `Cyrillic matches regardless of case`() {
        assertEquals(listOf(7..10), matchRanges("Группа Кино", "кино"))
    }

    @Test
    fun `Ё and Е match each other and accents fold`() {
        assertEquals(listOf(0..2), matchRanges("Ёлка", "елк"))
        assertEquals(listOf(0..2), matchRanges("Élan", "ela"))
    }

    @Test
    fun `every word of the query is marked, touching matches merged`() {
        assertEquals(listOf(0..3, 5..10), matchRanges("Кино Звезда", "звезда кино"))
        assertEquals(listOf(0..5), matchRanges("abcdef", "abc def"))
    }

    @Test
    fun `repeated occurrences are all marked`() {
        assertEquals(listOf(0..1, 3..4), matchRanges("la la", "la"))
    }

    @Test
    fun `nothing matching marks nothing`() {
        assertEquals(emptyList<IntRange>(), matchRanges("Metallica", "кино"))
        assertEquals(emptyList<IntRange>(), matchRanges("Metallica", "  "))
    }
}
