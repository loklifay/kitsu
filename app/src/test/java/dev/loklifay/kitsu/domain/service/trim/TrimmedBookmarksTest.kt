package dev.loklifay.kitsu.domain.service.trim

import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TrimmedBookmarksTest {

    private val zone = AudioBookmarkEntity(id = 1, trackId = 3, positionMs = 20_000, endPositionMs = 40_000)
    private val point = zone.copy(positionMs = 40_000, endPositionMs = null)

    @Test
    fun `a zone that ends where a cut begins stays whole, a point there goes`() {
        val plan = TrimPlan.ofMillis(60_000, 0, 60_000, cuts = listOf(40_000L..50_000L))

        assertEquals(zone, zone.carriedThrough(plan))
        assertNull(point.carriedThrough(plan))
    }

    @Test
    fun `a zone that ends where the file now ends stays whole`() {
        val plan = TrimPlan.ofMillis(60_000, 10_000, 40_000)

        assertEquals(zone.copy(positionMs = 10_000, endPositionMs = 30_000), zone.carriedThrough(plan))
    }

    @Test
    fun `a zone cut from either side keeps the rest, and one cut whole goes`() {
        val head = TrimPlan.ofMillis(60_000, 30_000, 60_000)

        assertEquals(zone.copy(positionMs = 0, endPositionMs = 10_000), zone.carriedThrough(head))
        assertEquals(point.copy(positionMs = 10_000), point.carriedThrough(head))
        assertNull(zone.carriedThrough(TrimPlan.ofMillis(60_000, 45_000, 60_000)))
    }
}
