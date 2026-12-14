package dev.loklifay.kitsu.service.session

import android.app.Service
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.IntegrationPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.domain.model.MatchSource
import dev.loklifay.kitsu.domain.model.TrackMatch
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A composer's search is counted from ids and read a page at a time: a car never loads their whole catalogue. */
@RunWith(RobolectricTestRunner::class)
class BrowseSearchTest {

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
    private val trackOrders = mockk<TrackOrderRepository> {
        every { observeComposer("Bach") } returns flowOf(TrackOrder(longArrayOf(1, 2, 3, 4, 5)))
    }

    private val search = BrowseSearch(
        trackRepository = trackRepository,
        trackOrders = trackOrders,
        items = BrowseItemFactory(service, preferences, CoroutineScope(Dispatchers.Unconfined)),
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

    @Test
    fun `a composer's tracks are counted and paged from their ids`() = runTest {
        coEvery { trackOrders.rows(listOf(3L, 4L)) } returns listOf(track(4), track(3))

        val count = search.count("bach")
        val rows = search.rows("bach", page = 1, pageSize = 2)

        assertEquals(5, count)
        assertEquals(listOf("3", "4"), rows.map { it.mediaId })
        coVerify(exactly = 1) { trackOrders.rows(any()) }
        verify(exactly = 0) { trackRepository.getTracksByComposer(any()) }
    }

    @Test
    fun `a cached search hands out its tracks as they are now`() = runTest {
        val found = listOf(track(1), track(2), track(3)).map { TrackMatch(it, MatchSource.EXACT) }
        every { trackRepository.searchMatches("song", any()) } returns flowOf(found)
        search.count("song")
        coEvery { trackOrders.rows(listOf(1L, 2L, 3L)) } returns
            listOf(track(2).copy(isHidden = true), track(1).copy(filePath = "/music/renamed.mp3"))

        val tracks = search.tracks(checkNotNull(search.hits("song")).ids.asList())

        assertEquals(listOf("/music/renamed.mp3"), tracks.map { it.filePath })
        assertEquals(listOf("1"), search.rows("song", page = 0, pageSize = 10).map { it.mediaId })
        verify(exactly = 1) { trackRepository.searchMatches("song", any()) }
    }
}
