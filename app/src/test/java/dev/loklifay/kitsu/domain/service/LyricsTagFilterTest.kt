package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A greedy `[word:anything]` match would swallow a line ending in a bracket: `[00:12.34] [Chorus]` must survive. */
class LyricsTagFilterTest {

    private val parser = LyricsParserService()

    @Test
    fun `a lyric line that ends in a bracket is kept`() {
        val lines = parser.parseLrc("[00:12.34] [Chorus]")

        assertEquals(listOf("[Chorus]"), lines.map { it.text })
    }

    @Test
    fun `metadata headers carry no lyrics`() {
        val lines = parser.parseLrc("[ar:Artist]\n[length:03:21]\n[00:05.00]Первая")

        assertEquals(listOf("Первая"), lines.map { it.text })
    }

    @Test
    fun `a timestamp with no text is not a line`() {
        val lines = parser.parseLrc("[00:00.00]\n[00:05.00]Первая")

        assertEquals(listOf("Первая"), lines.map { it.text })
    }

    @Test
    fun `one text repeated at several timestamps becomes several lines`() {
        val lines = parser.parseLrc("[00:10.00][00:30.00]Припев")

        assertEquals(listOf(10_000L, 30_000L), lines.map { it.timestampMs })
    }
}
