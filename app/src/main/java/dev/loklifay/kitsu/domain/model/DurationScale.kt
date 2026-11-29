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

    /**
     * Track counts per band between neighbouring stops, the last band open-ended, from [buckets] of
     * [bucketSec]-second width keyed by their index, as the database groups them.
     */
    fun histogram(buckets: Map<Long, Int>, bucketSec: Int): IntArray {
        val bands = IntArray(STOPS_SEC.size)
        buckets.forEach { (bucket, count) ->
            val seconds = bucket * bucketSec
            val band = STOPS_SEC.indexOfLast { it <= seconds }.coerceAtLeast(0)
            bands[band] += count
        }
        return bands
    }

    fun outside(bands: IntArray, min: Int, max: Int): Int = bands.indices.sumOf { band ->
        if (band < min || band >= max) bands[band] else 0
    }
}
