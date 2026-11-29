package dev.loklifay.kitsu.ui.components.stats

import dev.loklifay.kitsu.domain.service.StatsBucketUnit
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StatsFormattingTest {

    @Test
    fun `a change is a whole percentage of the previous period`() {
        assertEquals(50, percentChange(150, 100))
        assertEquals(-25, percentChange(75, 100))
        assertEquals(0, percentChange(100, 100))
    }

    @Test
    fun `nothing before means no percentage at all`() {
        assertNull(percentChange(10, null))
        assertNull(percentChange(10, 0))
    }

    @Test
    fun `a short chart names every bar`() {
        assertEquals((0 until 7).toSet(), labelledBars(7))
    }

    @Test
    fun `a long chart names every n-th bar and always the newest`() {
        val labelled = labelledBars(30, maxLabels = 8)

        assertTrue(29 in labelled)
        assertTrue(labelled.size <= 8)
        assertEquals(setOf(29, 25, 21, 17, 13, 9, 5, 1), labelled)
    }

    @Test
    fun `bars are named by hour, day, month and year`() {
        val zone = ZoneId.of("Europe/Moscow")
        val at = ZonedDateTime.of(2026, 9, 27, 14, 0, 0, 0, zone).toInstant().toEpochMilli()

        assertEquals("14", bucketLabel(at, StatsBucketUnit.HOUR, zone, Locale.ENGLISH))
        assertEquals("27", bucketLabel(at, StatsBucketUnit.DAY, zone, Locale.ENGLISH))
        assertEquals("Sep", bucketLabel(at, StatsBucketUnit.MONTH, zone, Locale.ENGLISH))
        assertEquals("2026", bucketLabel(at, StatsBucketUnit.YEAR, zone, Locale.ENGLISH))
    }
}
