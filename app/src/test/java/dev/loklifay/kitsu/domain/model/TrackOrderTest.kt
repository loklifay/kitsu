package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A grouped order puts a header before every run, so a row's position counts the headers above it,
 * and the rail files a name where its sort key puts it.
 */
class TrackOrderTest {

    private val grouped = TrackOrder(
        ids = longArrayOf(1, 2, 3, 4, 5),
        runs = listOf(TrackRun("A", 0, 2), TrackRun("B", 2, 1), TrackRun("C", 3, 2)),
    )

    @Test
    fun `the first track sits under its group header`() {
        assertEquals(1, grouped.positionOfRow(grouped.rowOf(1)))
    }

    @Test
    fun `a later group counts every header and track before it`() {
        assertEquals(7, grouped.positionOfRow(grouped.rowOf(5)))
    }

    @Test
    fun `a track the order does not hold has no row`() {
        assertEquals(-1, grouped.rowOf(42))
    }

    @Test
    fun `every position reads back as the header or row laid out there`() {
        val laidOut = listOf(
            OrderEntry.Header(0),
            OrderEntry.Row(0),
            OrderEntry.Row(1),
            OrderEntry.Header(1),
            OrderEntry.Row(2),
            OrderEntry.Header(2),
            OrderEntry.Row(3),
            OrderEntry.Row(4),
        )

        assertEquals(laidOut.size, grouped.entryCount)
        assertEquals(laidOut, (0 until grouped.entryCount).map(grouped::entryAt))
        laidOut.forEachIndexed { position, entry ->
            if (entry is OrderEntry.Row) assertEquals(position, grouped.positionOfRow(entry.row))
        }
    }

    @Test
    fun `a plain order is its rows`() {
        val plain = TrackOrder(longArrayOf(7, 8))

        assertEquals(2, plain.entryCount)
        assertEquals(OrderEntry.Row(1), plain.entryAt(1))
        assertEquals(1, plain.positionOfRow(1))
    }

    @Test
    fun `a run plays as its own ids`() {
        assertEquals(listOf(4L, 5L), grouped.idsOf(TrackRun("C", 3, 2)).toList())
    }

    @Test
    fun `the rail files folded keys, everything else under the hash`() {
        val letters = RailLetters.of(listOf("elan", "елка", "2pac", null, "abba")) { it }

        assertEquals(listOf('E', 'Е', '#', '#', 'A'), (0 until 5).map { letters.at(it) })
        assertEquals(setOf('E', 'Е', '#', 'A'), letters.available)
        assertEquals(2, letters.firstRowOf('#'))
    }
}
