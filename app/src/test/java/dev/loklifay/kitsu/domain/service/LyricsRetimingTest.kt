package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Moving lines never reorders them; a trim carries lines with the audio and drops those whose start was cut. */
class LyricsRetimingTest {

    private val parser = LyricsParserService()
    private val lines = parser.parseLrc("[00:10.00]Раз\n[00:20.00]<00:20.00>Два <00:21.00>слова\n[00:30.00]Три")

    @Test
    fun `a line moved alone stays between its neighbours`() {
        assertEquals(listOf(10_000L, 25_000L, 30_000L), lines.retimed(1, 25_000, fromHere = false).times())
        assertEquals(listOf(10_000L, 29_999L, 30_000L), lines.retimed(1, 45_000, fromHere = false).times())
        assertEquals(listOf(10_000L, 10_010L, 30_000L), lines.retimed(1, 2_000, fromHere = false).times())
    }

    @Test
    fun `a line moved up to its neighbour stays a line of its own once saved`() {
        val moved = lines.retimed(1, 45_000, fromHere = false)

        val readBack = parser.parseLrc(parser.generateLrc(moved))

        assertEquals(listOf("Раз", "Два слова", "Три"), readBack.map { it.text })
        assertEquals(listOf(29_990L, 30_990L), readBack[1].words?.map { it.timestampMs })
        assertNull(readBack[1].translation)
    }

    @Test
    fun `a line with no room between its neighbours stays where it was`() {
        val close = parser.parseLrc("[00:10.00]Раз\n[00:10.005]Два\n[00:10.01]Три")

        assertEquals(close, close.retimed(1, 20_000, fromHere = false))
    }

    @Test
    fun `a line moved with the rest takes them along and keeps its words in step`() {
        val moved = lines.retimed(1, 22_000, fromHere = true)

        assertEquals(listOf(10_000L, 22_000L, 32_000L), moved.times())
        assertEquals(listOf(22_000L, 23_000L), moved[1].words?.map { it.timestampMs })
    }

    @Test
    fun `the rest cannot be pulled past the line before`() {
        assertEquals(listOf(10_000L, 10_010L, 20_010L), lines.retimed(1, 0, fromHere = true).times())
    }

    @Test
    fun `a trim carries lines with the audio and drops a line whose start was cut`() {
        // The first 5 s and 15–25 s are cut.
        val carried = lines.carriedThrough(offsetMs = 0) { ms -> mapThroughCuts(ms) }

        assertEquals(listOf("Раз", "Три"), carried.map { it.text })
        assertEquals(listOf(5_000L, 15_000L), carried.times())
    }

    @Test
    fun `an offset set by ear stays the same against the trimmed audio`() {
        // Shown 2 s early: "Раз" is heard at 8 s, which lands at 3 s once the first 5 s are gone.
        val carried = lines.carriedThrough(offsetMs = 2_000) { ms -> (ms - 5_000).takeIf { it >= 0 } }

        assertEquals(listOf(5_000L, 15_000L, 25_000L), carried.times())
    }

    @Test
    fun `lines after the last tap follow it, and none starts before the one above`() {
        val tapped = lines.toMutableList().apply { this[0] = this[0].movedBy(5_000) }

        assertEquals(listOf(15_000L, 25_000L, 35_000L), tapped.syncedUpTo(0, lines).times())
    }

    @Test
    fun `a tap past its old neighbour pushes it along instead of reordering`() {
        val tapped = lines.toMutableList().apply { this[1] = this[1].movedBy(15_000) }

        assertEquals(listOf(10_000L, 35_000L, 45_000L), tapped.syncedUpTo(1, lines).times())
        val earlier = lines.toMutableList().apply { this[2] = this[2].movedBy(-25_000) }
        assertEquals(listOf(10_000L, 20_000L, 20_010L), earlier.syncedUpTo(2, lines).times())
    }

    private fun mapThroughCuts(ms: Long): Long? = when {
        ms < 5_000 -> null
        ms < 15_000 -> ms - 5_000
        ms < 25_000 -> null
        else -> ms - 15_000
    }

    private fun List<LyricsLine>.times() = map { it.timestampMs }
}
