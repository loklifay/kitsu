package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Unsynchronized text has only zero timestamps, so "last line before the position" would scroll it to the end. */
class LyricsLineLookupTest {

    private val parser = LyricsParserService()

    @Test
    fun `plain text has no current line`() {
        val lines = parser.parsePlainText("Первая\nВторая\nТретья")

        assertEquals(-1, parser.findCurrentLineIndex(lines, 0))
        assertEquals(-1, parser.findCurrentLineIndex(lines, 200_000))
    }

    @Test
    fun `a sync the user abandoned halfway is not followed`() {
        val lines = listOf(LyricsLine(5_000, "Первая"), LyricsLine(0, "Вторая"))

        assertEquals(-1, parser.findCurrentLineIndex(lines, 10_000))
    }

    @Test
    fun `nothing is current before the first timestamp`() {
        assertEquals(-1, parser.findCurrentLineIndex(timed(), 5_000))
    }

    @Test
    fun `the line the position has passed is the current one`() {
        assertEquals(0, parser.findCurrentLineIndex(timed(), 15_000))
        assertEquals(1, parser.findCurrentLineIndex(timed(), 25_000))
    }

    @Test
    fun `a line is current from its own timestamp on`() {
        assertEquals(1, parser.findCurrentLineIndex(timed(), 20_000))
    }

    @Test
    fun `the last line stays current past the end of the song`() {
        assertEquals(2, parser.findCurrentLineIndex(timed(), 500_000))
    }

    @Test
    fun `two lines sharing a timestamp are one line to follow`() {
        val lines = parser.parseLrc("[00:10.00]Первая\n[00:10.00]Вторая")

        assertEquals(0, parser.findCurrentLineIndex(lines, 10_000))
    }

    @Test
    fun `only timed lines are places to seek to`() {
        assertEquals(false, parser.parsePlainText("Первая\nВторая").isTimed())
        assertEquals(false, listOf(LyricsLine(5_000, "Первая"), LyricsLine(0, "Вторая")).isTimed())
        assertEquals(true, timed().isTimed())
    }

    private fun timed() = parser.parseLrc("[00:10.00]Первая\n[00:20.00]Вторая\n[00:30.00]Третья")
}
