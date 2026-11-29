package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Fuzzy search turns this distance into a similarity by dividing it by the longer length, so an
 * over-estimate silently drops candidates the user really did type.
 */
class LevenshteinDistanceTest {

    @Test
    fun `a short query inside a much longer word costs only the extra letters`() {
        assertEquals(4, SearchService.levenshteinDistance("ab", "abcdef"))
    }

    @Test
    fun `identical strings are zero apart`() {
        assertEquals(0, SearchService.levenshteinDistance("kavinsky", "kavinsky"))
    }

    @Test
    fun `an empty side costs the whole other side`() {
        assertEquals(5, SearchService.levenshteinDistance("", "night"))
        assertEquals(5, SearchService.levenshteinDistance("night", ""))
    }

    @Test
    fun `one wrong letter is one edit`() {
        assertEquals(1, SearchService.levenshteinDistance("nightcall", "nightball"))
    }

    @Test
    fun `a transposition costs two edits`() {
        assertEquals(2, SearchService.levenshteinDistance("kavinsky", "kavinksy"))
    }

    @Test
    fun `Cyrillic is compared by character, not by byte`() {
        assertEquals(1, SearchService.levenshteinDistance("кино", "кина"))
    }

    @Test
    fun `the distance does not depend on argument order`() {
        assertEquals(
            SearchService.levenshteinDistance("протовижн", "протовижен"),
            SearchService.levenshteinDistance("протовижен", "протовижн"),
        )
    }
}
