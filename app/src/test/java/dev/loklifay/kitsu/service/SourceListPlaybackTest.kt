package dev.loklifay.kitsu.service

import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.data.repository.StoredSourceList
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Saving a long queue: the window in the player, then the rest of each source list from where loading stopped. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SourceListPlaybackTest {

    private val listIds = LongArray(LIST_SIZE) { it + 1L }
    private val queues = mockk<QueueRepository>(relaxed = true) { coEvery { activeQueueId() } returns QUEUE_ID }
    private val sources = mockk<QueueSourceRepository>()
    private val playback = SourceListPlayback(
        ioDispatcher = UnconfinedTestDispatcher(),
        queues = queues,
        sources = sources,
        externalMedia = mockk(),
        tracksById = { emptyList() },
        unknownArtist = { "Unknown artist" },
    )

    private fun sourced(position: Int) =
        MediaItem.Builder().setMediaId("${listIds[position]}").build().fromSource(position, GENERATION)

    @Test
    fun `an item removed from the end of the window is not saved with the rest of the list`() = runTest {
        val loadedTo = 150
        coEvery { sources.storedSourceListsOf(QUEUE_ID) } returns listOf(
            StoredSourceList(GENERATION, listIds, seed = null, SourceWindow(LIST_SIZE - loadedTo, 0), source = ""),
        )
        val items = (0 until loadedTo - 1).map(::sourced) + MediaItem.Builder().setMediaId("9999").build()

        val saved = playback.wholeQueue(items, repeatsAll = false)

        val expected = (1L until loadedTo.toLong()) + ((loadedTo + 1L)..LIST_SIZE.toLong()) + 9_999L
        assertEquals(expected, saved)
    }

    @Test
    fun `an opened file and a stream are not saved with the queue`() = runTest {
        coEvery { sources.storedSourceListsOf(QUEUE_ID) } returns emptyList()
        val items = listOf("-1", "5", "radio:3", "5").map { MediaItem.Builder().setMediaId(it).build() }

        assertEquals(listOf(5L, 5L), playback.wholeQueue(items, repeatsAll = false))
    }

    private companion object {
        const val QUEUE_ID = 1L
        const val GENERATION = 77L
        const val LIST_SIZE = 600
    }
}
