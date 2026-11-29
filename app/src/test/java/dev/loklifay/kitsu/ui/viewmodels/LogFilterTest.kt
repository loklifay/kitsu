package dev.loklifay.kitsu.ui.viewmodels

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Every warning in the app is written to the log, so the filters are what makes the screen usable.
 * They are applied in SQL (`ErrorLogFilterQueryTest`); this is what the screen hands the query.
 */
class LogFilterTest {

    @Test
    fun `an untouched filter is not active and narrows nothing`() {
        val filter = LogFilter()

        assertFalse(filter.isActive)
        assertEquals(0L, filter.since(NOW))
        assertNull(filter.glob())
    }

    @Test
    fun `a period keeps what is younger than its window`() {
        assertEquals(NOW - HOUR_MS, LogFilter(period = LogPeriod.HOUR).since(NOW))
    }

    @Test
    fun `a blank query searches nothing`() {
        assertNull(LogFilter(query = "  ").glob())
    }

    @Test
    fun `every kind of narrowing marks the filter active`() {
        assertTrue(LogFilter(severity = "ERROR").isActive)
        assertTrue(LogFilter(category = "NETWORK").isActive)
        assertTrue(LogFilter(period = LogPeriod.DAY).isActive)
        assertTrue(LogFilter(query = "x").isActive)
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
        const val HOUR_MS = 60 * 60 * 1000L
    }
}
