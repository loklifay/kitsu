package dev.loklifay.kitsu.ui.components.stats

import dev.loklifay.kitsu.domain.service.StatsBucketUnit
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Whole-percent change from [previous]; null when there is no previous period or it is empty. */
fun percentChange(current: Long, previous: Long?): Int? {
    if (previous == null || previous <= 0L) return null
    return ((current - previous) * PERCENT / previous.toDouble()).roundToInt()
}

fun bucketLabel(startMs: Long, unit: StatsBucketUnit, zone: ZoneId, locale: Locale): String {
    val at = Instant.ofEpochMilli(startMs).atZone(zone)
    return when (unit) {
        StatsBucketUnit.HOUR -> at.hour.toString()
        StatsBucketUnit.DAY -> at.dayOfMonth.toString()
        StatsBucketUnit.MONTH -> at.month.getDisplayName(TextStyle.SHORT_STANDALONE, locale).trimEnd('.')
        StatsBucketUnit.YEAR -> at.year.toString()
    }
}

/**
 * Every bar is labelled while they fit, otherwise every n-th counted back from the last,
 * so the newest is always named.
 */
fun labelledBars(count: Int, maxLabels: Int = MAX_LABELS): Set<Int> {
    if (count <= maxLabels) return (0 until count).toSet()
    val step = (count + maxLabels - 1) / maxLabels
    return (count - 1 downTo 0 step step).toSet()
}

private const val PERCENT = 100
private const val MAX_LABELS = 8
