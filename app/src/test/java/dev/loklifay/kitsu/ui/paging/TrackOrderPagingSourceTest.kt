package dev.loklifay.kitsu.ui.paging

import androidx.paging.PagingSource.LoadResult
import androidx.paging.testing.TestPager
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.TrackRun
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pages are ranges of the order's positions: a jump loads only the rows it lands on, headers sit where
 * the order lays them out, and a row deleted since the order was read keeps its place empty.
 */
class TrackOrderPagingSourceTest {

    private val requested = mutableListOf<List<Long>>()
    private val library = (1L..1000L).associateWith(::track).toMutableMap()

    private suspend fun rows(ids: List<Long>): List<Track> {
        requested += ids
        return ids.mapNotNull(library::get)
    }

    @Test
    fun `a jump deep into the list loads the rows it lands on and counts the rest`() = runTest {
        val pager = pagerOver(TrackOrder((1L..1000L).toList().toLongArray()))

        val page = pager.refresh(initialKey = 700) as LoadResult.Page

        assertEquals(700, page.itemsBefore)
        assertEquals(1000 - 700 - TrackOrderPagingSource.CONFIG.initialLoadSize, page.itemsAfter)
        assertEquals(701L, (page.data.first() as TrackEntry.Row).track.id)
        assertEquals(listOf((701L..820L).toList()), requested)
    }

    @Test
    fun `headers sit before their runs and load nothing`() = runTest {
        val order = TrackOrder(longArrayOf(5, 6, 7), runs = listOf(TrackRun("A", 0, 2), TrackRun("B", 2, 1)))
        val pager = pagerOver(order)

        val page = pager.refresh() as LoadResult.Page

        assertEquals(
            listOf("run:0:A", 5L, 6L, "run:1:B", 7L),
            page.data.map(TrackEntry::key),
        )
        assertEquals(listOf(listOf(5L, 6L, 7L)), requested)
    }

    @Test
    fun `a row deleted after the order was read stays in place, drawing nothing`() = runTest {
        library.remove(2L)
        val pager = pagerOver(TrackOrder(longArrayOf(1, 2, 3)))

        val page = pager.refresh() as LoadResult.Page

        assertEquals(3, page.data.size)
        assertTrue(page.data[1] is TrackEntry.Gone)
    }

    /** A playlist holds one track twice; its rows are keyed by entry, and the track is read once. */
    @Test
    fun `a playlist's rows are keyed by their entries`() = runTest {
        library.remove(3L)
        val order = TrackOrder(longArrayOf(1, 2, 1, 3), entryIds = longArrayOf(10, 11, 12, 13))
        val pager = pagerOver(order)

        val page = pager.refresh() as LoadResult.Page

        assertEquals(listOf(10L, 11L, 12L, "gone:13"), page.data.map(TrackEntry::key))
        assertEquals(1L, (page.data[2] as TrackEntry.Row).track.id)
    }

    @Test
    fun `scrolling back from a jump loads the page before it`() = runTest {
        val pager = pagerOver(TrackOrder((1L..1000L).toList().toLongArray()))
        pager.refresh(initialKey = 500)

        val page = pager.prepend() as LoadResult.Page

        assertEquals(500 - TrackOrderPagingSource.CONFIG.pageSize, page.itemsBefore)
        assertEquals(441L, (page.data.first() as TrackEntry.Row).track.id)
    }

    private fun pagerOver(order: TrackOrder) =
        TestPager(TrackOrderPagingSource.CONFIG, TrackOrderPagingSource(order, ::rows))

    private fun track(id: Long) = Track(
        id = id,
        title = "Song $id",
        artist = "Artist",
        duration = 0,
        filePath = "",
        fileName = "",
        fileSize = 0,
    )
}
