package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** `[offset:]` is milliseconds, and a positive one makes the text appear sooner, words included. */
class LyricsOffsetTest {

    private val parser = LyricsParserService()

    @Test
    fun `a positive offset moves every line earlier`() {
        val lines = parser.parseLrc("[offset:+500]\n[00:10.00]Первая\n[00:20.00]Вторая")

        assertEquals(listOf(9_500L, 19_500L), lines.map { it.timestampMs })
    }

    @Test
    fun `a negative offset moves them later`() {
        val lines = parser.parseLrc("[offset:-250]\n[00:10.00]Первая")

        assertEquals(10_250L, lines.single().timestampMs)
    }

    @Test
    fun `no line is pulled before the start of the track`() {
        val lines = parser.parseLrc("[offset:1000]\n[00:00.50]Первая")

        assertEquals(0L, lines.single().timestampMs)
    }

    @Test
    fun `word timings shift with their line`() {
        val lines = parser.parseLrc("[offset:100]\n[00:10.00]<00:10.00>Раз <00:10.50>два")

        assertEquals(listOf(9_900L, 10_400L), lines.single().words?.map { it.timestampMs })
    }
}
