package dev.loklifay.kitsu.util

/**
 * Monotonic time for intervals. Unlike [WallClock] it ignores clock changes and keeps running in deep sleep.
 */
fun interface ElapsedClock {
    fun elapsedMs(): Long
}
