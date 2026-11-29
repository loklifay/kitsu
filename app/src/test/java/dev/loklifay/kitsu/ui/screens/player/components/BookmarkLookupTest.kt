package dev.loklifay.kitsu.ui.screens.player.components

import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Which bookmark the sheet highlights while the track plays, and which one a tap on the seek bar
 * lands on exactly instead of the pixel under the finger.
 */
class BookmarkLookupTest {

    private val point10 = bookmark(id = 1, at = 10_000)
    private val point40 = bookmark(id = 2, at = 40_000)
    private val zone = bookmark(id = 3, at = 20_000, end = 30_000)
    private val all = listOf(point10, point40, zone)

    @Test
    fun `nothing is highlighted before the first bookmark`() {
        assertNull(activeBookmarkId(all, 5_000))
    }

    @Test
    fun `the last point already passed is the current one`() {
        assertEquals(1L, activeBookmarkId(all, 15_000))
        assertEquals(2L, activeBookmarkId(all, 90_000))
    }

    @Test
    fun `a zone that holds the position wins over the point before it`() {
        assertEquals(3L, activeBookmarkId(all, 25_000))
    }

    @Test
    fun `a tap close to a mark lands on the bookmark, the closest one first`() {
        // 100 s over 1000 px: 10 s is at 100 px, 40 s at 400 px.
        assertEquals(point10, bookmarkNear(all, x = 108f, width = 1000f, durationMs = 100_000, snapPx = 12f))
        assertNull(bookmarkNear(all, x = 130f, width = 1000f, durationMs = 100_000, snapPx = 12f))
    }

    private fun bookmark(id: Long, at: Long, end: Long? = null) =
        AudioBookmarkEntity(id = id, trackId = 1, positionMs = at, endPositionMs = end)
}
