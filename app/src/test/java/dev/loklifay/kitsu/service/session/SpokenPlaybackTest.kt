@file:androidx.annotation.OptIn(UnstableApi::class)

package dev.loklifay.kitsu.service.session

import android.app.Service
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.IntegrationPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.domain.model.MatchSource
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackMatch
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.service.ExternalMediaResolver
import dev.loklifay.kitsu.service.SourceListHead
import dev.loklifay.kitsu.service.playback.QueueSourceFeeder
import dev.loklifay.kitsu.service.sourceGeneration
import dev.loklifay.kitsu.service.sourcePosition
import dev.loklifay.kitsu.util.Constants
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A spoken composer never loads their whole catalogue: a long one goes over as the queue's source list. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SpokenPlaybackTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val service = mockk<Service> {
        every { getString(any()) } answers { context.getString(firstArg()) }
    }
    private val preferences = mockk<UserPreferencesRepository> {
        every { integrationPreferences } returns flowOf(IntegrationPreferences())
    }
    private val trackRepository = mockk<TrackRepository> {
        every { getComposersWithCount() } returns flowOf(listOf(ComposerWithCount("Bach", null, trackCount = 5)))
    }

    // Reversed, as rows read by id come back in no particular order.
    private val trackOrders = mockk<TrackOrderRepository> {
        val ids = slot<List<Long>>()
        coEvery { rows(capture(ids)) } answers { ids.captured.reversed().map(::track) }
    }
    private val queues = mockk<QueueRepository>(relaxed = true) {
        coEvery { activeQueueId() } returns QUEUE_ID
    }
    private val sources = mockk<QueueSourceRepository>(relaxed = true)
    private val feeder = mockk<QueueSourceFeeder>(relaxed = true)
    private val externalMedia = mockk<ExternalMediaResolver> {
        every { isAccessible(any()) } answers { firstArg<Track>().id != GONE_ID }
    }

    private val spoken = SpokenPlayback(
        search = BrowseSearch(
            trackRepository = trackRepository,
            trackOrders = trackOrders,
            items = BrowseItemFactory(service, preferences, CoroutineScope(Dispatchers.Unconfined)),
        ),
        queueItems = QueueItems(service, mockk()),
        trackOrders = trackOrders,
        queues = queues,
        feeder = feeder,
        sources = sources,
        externalMedia = externalMedia,
        ioDispatcher = UnconfinedTestDispatcher(),
    )

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Bach",
        duration = 180_000L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1_000L,
    ).toDomain()

    private fun composerOf(ids: LongArray) {
        every { trackOrders.observeComposer("Bach") } returns flowOf(TrackOrder(ids))
    }

    @Test
    fun `a long composer goes over whole as the source list, headed by its first readable track`() = runTest {
        val ids = LongArray(SourceListHead.DIRECT_LIMIT + 1) { it + 1L }
        val source = PlaybackSource.composer("Bach").encode()
        composerOf(ids)

        val items = spoken.items("bach")

        val stored = slot<LongArray>()
        val generation = slot<Long>()
        coVerify(exactly = 1) {
            sources.replaceSourceLists(QUEUE_ID, capture(generation), capture(stored), source)
        }
        assertArrayEquals(ids, stored.captured)
        assertEquals(listOf("2"), items.map { it.mediaId })
        assertEquals(1, items.single().sourcePosition())
        assertEquals(generation.captured, items.single().sourceGeneration())
        coVerify { queues.saveSource(QUEUE_ID, source) }
        verify { feeder.sourceChanged() }
        verify(exactly = 0) { trackRepository.getTracksByComposer(any()) }
    }

    @Test
    fun `a short composer plays whole, in album order`() = runTest {
        composerOf(longArrayOf(3, 1, 2))

        val items = spoken.items("bach")

        assertEquals(listOf("3", "1", "2"), items.map { it.mediaId })
        coVerify(exactly = 0) { sources.replaceSourceLists(any(), any(), any(), any()) }
        verify(exactly = 0) { trackRepository.getTracksByComposer(any()) }
    }

    @Test
    fun `a spoken song plays from where its file is now`() = runTest {
        every { trackRepository.getComposersWithCount() } returns flowOf(emptyList())
        every { trackRepository.searchMatches("song", any()) } returns
            flowOf(listOf(TrackMatch(track(3).copy(filePath = "/music/old.mp3"), MatchSource.EXACT)))

        val items = spoken.items("song")

        assertEquals("/music/3.mp3", items.single().mediaMetadata.extras?.getString(Constants.EXTRA_FILE_PATH))
    }

    private companion object {
        const val QUEUE_ID = 7L
        const val GONE_ID = 1L
    }
}
