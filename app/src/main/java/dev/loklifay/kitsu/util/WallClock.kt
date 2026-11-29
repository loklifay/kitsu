package dev.loklifay.kitsu.util

/**
 * Wall-clock time as an injectable dependency, so playback timing can be tested without waiting.
 */
fun interface WallClock {
    fun nowMs(): Long
}
