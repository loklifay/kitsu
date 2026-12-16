package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The range slider writes the same two settings the scan reads (seconds for the minimum, whole
 * minutes for the maximum), so every position has to land on a value those settings can hold.
 */
class DurationScaleTest {

    @Test
    fun `stored limits come back to the position they were saved from`() {
        listOf(0, 5, 30, 90, 600).forEach { seconds ->
            assertEquals(seconds, DurationScale.minSecondsAt(DurationScale.positionOfMin(seconds)))
        }
        listOf(1, 3, 10, 45, 180).forEach { minutes ->
            assertEquals(minutes, DurationScale.maxMinutesAt(DurationScale.positionOfMax(minutes)))
        }
    }

    @Test
    fun `no upper limit is the end past the last stop`() {
        assertEquals(DurationScale.NO_MAX, DurationScale.positionOfMax(0))
        assertEquals(0, DurationScale.maxMinutesAt(DurationScale.NO_MAX))
    }

    @Test
    fun `a limit saved between stops shows at the stop that keeps what it kept`() {
        assertEquals(30, DurationScale.minSecondsAt(DurationScale.positionOfMin(40)))
        assertEquals(20, DurationScale.maxMinutesAt(DurationScale.positionOfMax(16)))
    }

    @Test
    fun `the maximum snaps to whole minutes only`() {
        val between = DurationScale.STOPS_SEC.indexOf(90).toFloat()

        val snapped = DurationScale.snapMax(between)

        assertEquals(0, DurationScale.STOPS_SEC[snapped] % 60)
    }

    @Test
    fun `tracks fall into the band that starts at or below their length`() {
        // 5-second buckets: 0-4 s, 25-29 s, 60-64 s and a three-hour-plus track.
        val bands = DurationScale.histogram(
            listOf(bucket(0, 2), bucket(5, 1), bucket(12, 4), bucket(3000, 1)),
            bucketSec = 5,
        )

        val expected = IntArray(DurationScale.STOPS_SEC.size)
        expected[0] = 2
        expected[DurationScale.STOPS_SEC.indexOf(20)] = 1
        expected[DurationScale.STOPS_SEC.indexOf(60)] = 4
        expected[DurationScale.STOPS_SEC.lastIndex] = 1
        assertEquals(expected.asList(), bands.counts)
        assertEquals(8, bands.total)
    }

    @Test
    fun `outside counts what the range drops at both ends`() {
        val bands = DurationBands(
            counts = List(DurationScale.STOPS_SEC.size) { 1 },
            atStop = List(DurationScale.STOPS_SEC.size) { 0 },
        )
        val min = DurationScale.positionOfMin(30)
        val max = DurationScale.positionOfMax(10)

        assertEquals(min + (bands.counts.size - max), bands.outside(min, max))
    }

    @Test
    fun `nothing leaves an uncounted library or an unlimited range`() {
        val counted = DurationScale.histogram(listOf(bucket(0, 2), bucket(3000, 1)), bucketSec = 5)

        assertEquals(0, DurationBands().outside(DurationScale.positionOfMin(30), DurationScale.positionOfMax(1)))
        assertEquals(0, counted.outside(DurationScale.positionOfMin(0), DurationScale.NO_MAX))
    }

    private fun bucket(index: Long, count: Int) = DurationBucket(index, count, atStart = 0)
}
