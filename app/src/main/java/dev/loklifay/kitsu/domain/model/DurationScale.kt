package dev.loklifay.kitsu.domain.model

import kotlin.math.abs

/**
 * The one axis both duration limits live on: dense at the short end, sparse towards three hours.
 * Position [NO_MAX] is "no upper limit"; the minimum is stored in seconds, the maximum in whole minutes.
 */
object DurationScale {
    val STOPS_SEC = listOf(
        0, 5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 300, 600, 900, 1200, 1800, 2700, 3600, 5400, 7200, 10800,
    )
    val NO_MAX = STOPS_SEC.size

    private const val MAX_MIN_SEC = 600
    private const val SECONDS_PER_MINUTE = 60

    private val minPositions = STOPS_SEC.indices.filter { STOPS_SEC[it] <= MAX_MIN_SEC }
    private val maxPositions = STOPS_SEC.indices.filter {
        STOPS_SEC[it] >= SECONDS_PER_MINUTE && STOPS_SEC[it] % SECONDS_PER_MINUTE == 0
    } + NO_MAX

    fun positionOfMin(minSeconds: Int): Int = minPositions.lastOrNull { STOPS_SEC[it] <= minSeconds } ?: 0

    fun positionOfMax(maxMinutes: Int): Int = if (maxMinutes <= 0) {
        NO_MAX
    } else {
        maxPositions.first { it == NO_MAX || STOPS_SEC[it] >= maxMinutes * SECONDS_PER_MINUTE }
    }

    fun snapMin(position: Float): Int = minPositions.minBy { abs(it - position) }

    fun snapMax(position: Float): Int = maxPositions.minBy { abs(it - position) }

    fun minSecondsAt(position: Int): Int = STOPS_SEC[position.coerceIn(minPositions.first(), minPositions.last())]

    fun maxMinutesAt(position: Int): Int = if (position >= NO_MAX) 0 else STOPS_SEC[position] / SECONDS_PER_MINUTE

    /** Seconds at [position], or null for "no upper limit". */
    fun secondsAt(position: Int): Int? = STOPS_SEC.getOrNull(position)

    /** Gathers [buckets] of [bucketSec] seconds into bands. */
    fun histogram(buckets: List<DurationBucket>, bucketSec: Int): DurationBands {
        val counts = IntArray(STOPS_SEC.size)
        val atStop = IntArray(STOPS_SEC.size)
        buckets.forEach { bucket ->
            val seconds = bucket.bucket * bucketSec
            val band = STOPS_SEC.indexOfLast { it <= seconds }.coerceAtLeast(0)
            counts[band] += bucket.count
            if (STOPS_SEC[band].toLong() == seconds) atStop[band] += bucket.atStart
        }
        return DurationBands(counts.asList(), atStop.asList())
    }
}

/** [atStart] of the [count] tracks are exactly as long as the bucket's start. */
data class DurationBucket(val bucket: Long, val count: Int, val atStart: Int)

/**
 * Track counts between neighbouring stops of [DurationScale], the last band open-ended.
 * [atStop] counts the tracks exactly as long as the band's stop. Both are empty until the library is counted.
 */
data class DurationBands(val counts: List<Int> = emptyList(), val atStop: List<Int> = emptyList()) {
    val total: Int get() = counts.sum()

    /** Tracks the scan filter drops with the limits [min] and [max]; both limits are inclusive. */
    fun outside(min: Int, max: Int): Int =
        counts.withIndex().sumOf { (band, count) -> if (band < min || band >= max) count else 0 } -
            (atStop.getOrNull(max) ?: 0)
}
