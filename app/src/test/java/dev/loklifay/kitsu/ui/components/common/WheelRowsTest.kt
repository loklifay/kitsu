package dev.loklifay.kitsu.ui.components.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The sleep timer's minutes run round: 59 is followed by 00, and a preset turns the wheel the short
 * way instead of spinning it back through the whole hour.
 */
class WheelRowsTest {

    private val minutes = (0..59).toList()

    @Test
    fun `a plain wheel's rows are its values behind the blank rows`() {
        val rows = WheelRows(minutes, cyclic = false, padCount = 2)

        assertEquals(60, rows.count)
        assertEquals(15, rows.nearestRow(15, fromRow = 50))
        assertEquals(15, rows.centeredRow(rows.firstVisibleFor(15)))
    }

    @Test
    fun `a cyclic wheel starts mid-way and wraps from 59 to 00`() {
        val rows = WheelRows(minutes, cyclic = true, padCount = 2)
        val start = rows.initialRow(59)

        assertEquals(59, rows.valueAt(start))
        assertEquals(0, rows.valueAt(start + 1))
        assertEquals(start, rows.centeredRow(rows.firstVisibleFor(start)))
    }

    @Test
    fun `a cyclic wheel reaches a value the short way round`() {
        val rows = WheelRows(minutes, cyclic = true, padCount = 2)
        val at55 = rows.initialRow(55)

        assertEquals(at55 + 10, rows.nearestRow(5, fromRow = at55))
        assertEquals(at55 - 25, rows.nearestRow(30, fromRow = at55))
    }

    @Test
    fun `a value the wheel does not hold has no row`() {
        assertNull(WheelRows(minutes, cyclic = true, padCount = 2).nearestRow(75, fromRow = 0))
    }
}
