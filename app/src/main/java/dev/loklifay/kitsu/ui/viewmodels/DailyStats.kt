package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.local.dao.PlayInstant
import dev.loklifay.kitsu.util.CalendarDays
import java.time.ZonedDateTime
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** One week of listening, day by day, for the stats card on the album and artist screens. */
data class DailyStats(
    val playCounts: List<Int> = emptyList(),
    val listeningMs: List<Long> = emptyList(),
    val totalPlayCount: Int = 0,
    val totalListeningMs: Long = 0L,
    val dayLabels: List<String> = emptyList(),
)

/** The seven days ending today: each day's start, the end of today, and the day names. */
private class StatsWeek(val dayStarts: List<Long>, val endMs: Long, val dayLabels: List<String>) {

    fun bucket(plays: List<PlayInstant>): DailyStats {
        val playCounts = MutableList(dayStarts.size) { 0 }
        val listeningMs = MutableList(dayStarts.size) { 0L }
        for (play in plays) {
            val index = dayStarts.indexOfLast { play.playedAt >= it }
            if (index < 0) continue
            if (play.heard) playCounts[index] = playCounts[index] + 1
            listeningMs[index] = listeningMs[index] + play.durationPlayed
        }
        return DailyStats(
            playCounts = playCounts,
            listeningMs = listeningMs,
            totalPlayCount = playCounts.sum(),
            totalListeningMs = listeningMs.sum(),
            dayLabels = dayLabels,
        )
    }
}

/** Day names come from [Calendar] because `MainActivity` sets the default locale. */
private fun statsWeek(now: ZonedDateTime): StatsWeek {
    val day = Calendar.getInstance(TimeZone.getTimeZone(now.zone)).apply {
        timeInMillis = now.toInstant().toEpochMilli()
    }
    val dayStarts = mutableListOf<Long>()
    val labels = mutableListOf<String>()

    day.add(Calendar.DAY_OF_YEAR, -(STATS_DAYS - 1))
    repeat(STATS_DAYS) {
        dayStarts += day.startOfDay()
        labels += day.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault())
            ?: day.get(Calendar.DAY_OF_WEEK).toString()
        day.add(Calendar.DAY_OF_YEAR, 1)
    }
    return StatsWeek(dayStarts, endMs = day.startOfDay(), dayLabels = labels)
}

/** The week's card, reread on a new play in its range and on a new day. */
@OptIn(ExperimentalCoroutinesApi::class)
fun weeklyListeningStats(
    days: CalendarDays,
    plays: (startMs: Long, endMs: Long) -> Flow<List<PlayInstant>>,
): Flow<DailyStats> = days.observe().flatMapLatest { now ->
    val week = statsWeek(now)
    plays(week.dayStarts.first(), week.endMs).map(week::bucket)
}.distinctUntilChanged().flowOn(Dispatchers.Default)

private fun Calendar.startOfDay(): Long = (clone() as Calendar).apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private const val STATS_DAYS = 7
