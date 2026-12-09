package dev.loklifay.kitsu.domain.service

import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

enum class StatsBucketUnit(internal val step: ChronoUnit) {
    HOUR(ChronoUnit.HOURS),
    DAY(ChronoUnit.DAYS),
    MONTH(ChronoUnit.MONTHS),
    YEAR(ChronoUnit.YEARS),
}

/** The calendar stretch a period covers, cut into chart buckets in the device's zone so DST shifts stay one bucket. */
data class StatsWindow(
    /** Where the totals start; 0 for all time. They stay open at the top, as Home's do. */
    val startMs: Long,
    val unit: StatsBucketUnit,
    val bucketStarts: List<Long>,
    /** Where the last bucket ends, exclusive: the end of today, or of this month for months. */
    val endMs: Long,
    /** The stretch just before, for the deltas; null for all time. */
    val previous: LongRange?,
    /** Calendar days from the start through today, for the average per day. */
    val elapsedDays: Long,
    val previousDays: Long,
) {
    val buckets: List<LongRange>
        get() = bucketStarts.mapIndexed { index, start ->
            start until (bucketStarts.getOrNull(index + 1) ?: endMs)
        }
}

/** Today by hours, week and month by days, year by months; all time by months, then years past [MAX_ALL_TIME_MONTHS] */
fun StatsPeriod.window(now: ZonedDateTime = ZonedDateTime.now(), earliestPlayMs: Long? = null): StatsWindow {
    val zone = now.zone
    val today = now.toLocalDate()
    val tomorrow = today.plusDays(1).atStartOfDay(zone)
    return when (this) {
        StatsPeriod.TODAY -> {
            val start = today.atStartOfDay(zone)
            calendarWindow(start, tomorrow, StatsBucketUnit.HOUR, start.minusDays(1), today)
        }

        StatsPeriod.WEEK -> {
            val start = today.minusDays(DAYS_IN_WEEK - 1L).atStartOfDay(zone)
            calendarWindow(start, tomorrow, StatsBucketUnit.DAY, start.minusDays(DAYS_IN_WEEK.toLong()), today)
        }

        StatsPeriod.MONTH -> {
            val start = today.minusMonths(1).plusDays(1).atStartOfDay(zone)
            calendarWindow(start, tomorrow, StatsBucketUnit.DAY, start.minusMonths(1), today)
        }

        StatsPeriod.YEAR -> {
            val thisMonth = today.withDayOfMonth(1)
            val start = thisMonth.minusMonths(MONTHS_IN_YEAR - 1L).atStartOfDay(zone)
            val end = thisMonth.plusMonths(1).atStartOfDay(zone)
            calendarWindow(start, end, StatsBucketUnit.MONTH, start.minusYears(1), today)
        }

        StatsPeriod.ALL_TIME -> allTimeWindow(now, earliestPlayMs)
    }
}

private fun calendarWindow(
    start: ZonedDateTime,
    end: ZonedDateTime,
    unit: StatsBucketUnit,
    previousStart: ZonedDateTime,
    today: LocalDate,
): StatsWindow = StatsWindow(
    startMs = start.toInstant().toEpochMilli(),
    unit = unit,
    bucketStarts = bucketStarts(start, end, unit),
    endMs = end.toInstant().toEpochMilli(),
    previous = previousStart.toInstant().toEpochMilli() until start.toInstant().toEpochMilli(),
    elapsedDays = ChronoUnit.DAYS.between(start.toLocalDate(), today) + 1,
    previousDays = ChronoUnit.DAYS.between(previousStart.toLocalDate(), start.toLocalDate()),
)

private fun allTimeWindow(now: ZonedDateTime, earliestPlayMs: Long?): StatsWindow {
    val zone = now.zone
    val today = now.toLocalDate()
    val firstDay = earliestPlayMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today
    val firstMonth = firstDay.withDayOfMonth(1)
    val months = ChronoUnit.MONTHS.between(firstMonth, today.withDayOfMonth(1)) + 1
    val (unit, start, end) = if (months <= MAX_ALL_TIME_MONTHS) {
        Triple(StatsBucketUnit.MONTH, firstMonth, today.withDayOfMonth(1).plusMonths(1))
    } else {
        Triple(StatsBucketUnit.YEAR, firstDay.withDayOfYear(1), today.withDayOfYear(1).plusYears(1))
    }
    val endAt = end.atStartOfDay(zone)
    return StatsWindow(
        startMs = 0L,
        unit = unit,
        bucketStarts = if (earliestPlayMs == null) emptyList() else bucketStarts(start.atStartOfDay(zone), endAt, unit),
        endMs = endAt.toInstant().toEpochMilli(),
        previous = null,
        elapsedDays = ChronoUnit.DAYS.between(firstDay, today) + 1,
        previousDays = 0,
    )
}

private fun bucketStarts(start: ZonedDateTime, end: ZonedDateTime, unit: StatsBucketUnit): List<Long> =
    generateSequence(start) { it.plus(1, unit.step) }
        .takeWhile { it < end }
        .map { it.toInstant().toEpochMilli() }
        .toList()

private const val DAYS_IN_WEEK = 7
private const val MONTHS_IN_YEAR = 12

/** Three years of months is the widest chart that still reads; past that, a bar per year. */
private const val MAX_ALL_TIME_MONTHS = 36
