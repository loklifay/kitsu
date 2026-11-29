package dev.loklifay.kitsu.domain.service

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The chart's buckets are cut on the device's calendar, so a day that a DST change shortened is
 * still one day of 23 hours, and the totals start where the first bucket does.
 */
class StatsWindowTest {

    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun `today on the night the clocks go forward has 23 hours`() {
        val now = ZonedDateTime.of(LocalDateTime.of(2026, 3, 29, 15, 0), zone)

        val window = StatsPeriod.TODAY.window(now)

        assertEquals(StatsBucketUnit.HOUR, window.unit)
        assertEquals(23, window.bucketStarts.size)
        assertEquals(millisOf(LocalDate.of(2026, 3, 29)), window.startMs)
        assertEquals(millisOf(LocalDate.of(2026, 3, 28)) until window.startMs, window.previous)
    }

    @Test
    fun `a week is today and the six days before it, the previous week the seven before that`() {
        val now = ZonedDateTime.of(LocalDateTime.of(2026, 9, 27, 21, 30), zone)

        val window = StatsPeriod.WEEK.window(now)

        assertEquals(7, window.bucketStarts.size)
        assertEquals(millisOf(LocalDate.of(2026, 9, 21)), window.startMs)
        assertEquals(millisOf(LocalDate.of(2026, 9, 28)), window.endMs)
        assertEquals(millisOf(LocalDate.of(2026, 9, 14)), window.previous?.first)
        assertEquals(7L, window.elapsedDays)
        assertEquals(7L, window.previousDays)
    }

    @Test
    fun `a year is twelve months up to this one`() {
        val now = ZonedDateTime.of(LocalDateTime.of(2026, 9, 27, 12, 0), zone)

        val window = StatsPeriod.YEAR.window(now)

        assertEquals(StatsBucketUnit.MONTH, window.unit)
        assertEquals(12, window.bucketStarts.size)
        assertEquals(millisOf(LocalDate.of(2025, 10, 1)), window.startMs)
        assertEquals(millisOf(LocalDate.of(2026, 9, 1)), window.bucketStarts.last())
        assertEquals(millisOf(LocalDate.of(2026, 10, 1)), window.endMs)
    }

    @Test
    fun `the buckets cover the window without gaps or overlaps`() {
        val window = StatsPeriod.MONTH.window(ZonedDateTime.of(LocalDateTime.of(2026, 3, 31, 8, 0), zone))

        window.buckets.zipWithNext { earlier, later -> assertEquals(earlier.last + 1, later.first) }
        assertEquals(window.startMs, window.buckets.first().first)
        assertEquals(window.endMs - 1, window.buckets.last().last)
    }

    @Test
    fun `all time goes by months from the first play, and by years once that is long`() {
        val now = ZonedDateTime.of(LocalDateTime.of(2026, 9, 27, 12, 0), zone)

        val recent = StatsPeriod.ALL_TIME.window(now, earliestPlayMs = millisOf(LocalDate.of(2025, 11, 15)))
        val long = StatsPeriod.ALL_TIME.window(now, earliestPlayMs = millisOf(LocalDate.of(2019, 5, 2)))
        val never = StatsPeriod.ALL_TIME.window(now, earliestPlayMs = null)

        assertEquals(StatsBucketUnit.MONTH, recent.unit)
        assertEquals(11, recent.bucketStarts.size)
        assertEquals(0L, recent.startMs)
        assertNull(recent.previous)
        assertEquals(StatsBucketUnit.YEAR, long.unit)
        assertEquals(8, long.bucketStarts.size)
        assertTrue(never.bucketStarts.isEmpty())
    }

    private fun millisOf(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()
}
