package dev.loklifay.kitsu.ui.screens.trim

import dev.loklifay.kitsu.util.formatDuration

internal fun Long.trimTime(): String = "${formatDuration()}.${(this % MILLIS_PER_SECOND) / MILLIS_PER_TENTH}"

/** Milliseconds from "1:02.5", "62.5", "62", "1:02,5" or "1:02:03"; null for anything else. */
internal fun parseTrimTime(text: String): Long? {
    val parts = text.trim().replace(',', '.').split(':')
    if (parts.isEmpty() || parts.size > MAX_PARTS || parts.any { it.isBlank() }) return null
    val seconds = parts.last().toDoubleOrNull()?.takeIf { it >= 0 } ?: return null
    val whole = parts.dropLast(1).map { it.toLongOrNull()?.takeIf { value -> value >= 0 } ?: return null }
    val minutes = whole.fold(0L) { total, part -> total * SIXTY + part }
    return minutes * SIXTY * MILLIS_PER_SECOND + Math.round(seconds * MILLIS_PER_SECOND)
}

private const val MILLIS_PER_SECOND = 1_000L
private const val MILLIS_PER_TENTH = 100L
private const val SIXTY = 60L
private const val MAX_PARTS = 3
