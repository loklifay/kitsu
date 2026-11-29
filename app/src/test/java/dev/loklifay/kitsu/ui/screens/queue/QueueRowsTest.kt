package dev.loklifay.kitsu.ui.screens.queue

import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.service.QueueEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Rows are looked up by timeline index on every drag step, so positions are kept beside the rows
 * instead of scanned for, and must stay right through a move in either direction and a rebuild.
 */
class QueueRowsTest {

    private fun entries(vararg timelineIndices: Int) = timelineIndices.map { index ->
        QueueEntry(MediaItem.Builder().setMediaId("track-$index").build(), index)
    }

    private fun QueueRows.assertPositionsMatchRows() {
        entries.forEachIndexed { row, entry -> assertEquals(row, positionOf(entry.timelineIndex)) }
    }

    @Test
    fun `a row dragged down and every row it passed report where they are now`() {
        val rows = QueueRows().apply { replaceWith(entries(0, 1, 2, 3, 4, 5)) }

        rows.move(1, 4)

        assertEquals(listOf(0, 2, 3, 4, 1, 5), rows.entries.map { it.timelineIndex })
        rows.assertPositionsMatchRows()
    }

    @Test
    fun `a row dragged up and every row it passed report where they are now`() {
        val rows = QueueRows().apply { replaceWith(entries(0, 1, 2, 3, 4, 5)) }

        rows.move(5, 0)

        assertEquals(listOf(5, 0, 1, 2, 3, 4), rows.entries.map { it.timelineIndex })
        rows.assertPositionsMatchRows()
    }

    /** With shuffle on, rows follow the shuffle order, so a row's position is not its timeline index. */
    @Test
    fun `a rebuilt queue is looked up by timeline index, not by row`() {
        val rows = QueueRows().apply { replaceWith(entries(0, 1, 2)) }

        rows.replaceWith(entries(4, 2, 0, 3, 1))

        assertEquals(1, rows.positionOf(2))
        rows.assertPositionsMatchRows()
    }

    @Test
    fun `an index that is not in the queue has no position`() {
        val rows = QueueRows().apply { replaceWith(entries(0, 1, 2)) }

        assertEquals(-1, rows.positionOf(7))
        assertEquals(-1, rows.positionOf("header_next"))
        rows.replaceWith(emptyList())
        assertEquals(-1, rows.positionOf(0))
    }
}
