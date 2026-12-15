package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.viewModelScope
import dev.loklifay.kitsu.data.datastore.HomePreferences
import dev.loklifay.kitsu.data.datastore.PlaylistPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.service.PlaybackQueueController
import dev.loklifay.kitsu.service.UpcomingEntry
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val library = MutableStateFlow((1L..LIBRARY_SIZE).map(::track))
    private val days = MutableStateFlow(ZonedDateTime.parse("2026-06-14T23:50:00Z"))
    private val playlistSettings = MutableStateFlow(PlaylistPreferences(recentlyAddedPeriod = "month"))

    private val tracks = mockk<TrackRepository>(relaxed = true) {
        every { getLibraryTrackIds() } returns library.map { rows -> rows.map { it.id } }
        every { observeByIds(any()) } answers {
            val ids = firstArg<List<Long>>()
            library.map { rows -> ids.mapNotNull { id -> rows.firstOrNull { it.id == id } } }
        }
        every { getRecentlyAdded(any(), any()) } returns library
    }
    private val queue = mockk<PlaybackQueueController>(relaxed = true)
    private val playback = mockk<PlaybackManager>(relaxed = true) {
        every { playbackState } returns MutableStateFlow(PlaybackState())
        every { queue } returns this@HomeViewModelTest.queue
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    /** Section work resumes on Main, so it must finish before Main is reset. */
    @AfterEach
    fun tearDown() {
        runBlocking { opened.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private val opened = mutableListOf<HomeViewModel>()

    private fun home() = HomeViewModel(
        trackRepository = tracks,
        preferencesRepository = mockk<UserPreferencesRepository> {
            every { homePreferences } returns flowOf(HomePreferences(queuePreview = true, dailyMix = true))
            every { playlistPreferences } returns playlistSettings
        },
        playbackManager = playback,
        playbackHistoryDao = mockk(relaxed = true),
        calendarDays = { days },
        applicationScope = CoroutineScope(dispatcher),
    ).also(opened::add)

    /** Collected throughout, as on an open screen. */
    private fun <T> TestScope.shown(row: StateFlow<T>): StateFlow<T> =
        row.also { backgroundScope.launch { it.collect {} } }

    @Test
    fun `the daily mix shows a moved file's new path without another pick`() = runTest(dispatcher) {
        val dailyMix = shown(home().dailyMix)
        val picked = dailyMix.first { it.isNotEmpty() }

        library.value = library.value.map { it.copy(filePath = "/moved/${it.id}.mp3") }

        val moved = dailyMix.first { rows -> rows.isNotEmpty() && rows.all { it.filePath.startsWith("/moved/") } }
        assertEquals(picked.map { it.id }, moved.map { it.id })
    }

    @Test
    fun `the daily mix is another one from midnight`() = runTest(dispatcher) {
        val dailyMix = shown(home().dailyMix)
        val today = dailyMix.first { it.isNotEmpty() }

        days.value = days.value.plusMinutes(10)

        assertNotEquals(today, dailyMix.first { it.isNotEmpty() && it != today })
    }

    @Test
    fun `recently added turned off shows nothing, and all time everything`() = runTest(dispatcher) {
        val recentlyAdded = shown(home().recentlyAdded)
        assertEquals(library.value, recentlyAdded.first { it.isNotEmpty() })

        playlistSettings.value = PlaylistPreferences(recentlyAddedPeriod = "off")
        assertEquals(emptyList<Track>(), recentlyAdded.first { it.isEmpty() })

        playlistSettings.value = PlaylistPreferences(recentlyAddedPeriod = "all")
        assertEquals(library.value, recentlyAdded.first { it.isNotEmpty() })
        verify { tracks.getRecentlyAdded(0L, any()) }
    }

    @Test
    fun `the up next card follows its tracks and keeps the entry of a repeated one`() = runTest(dispatcher) {
        every { queue.upcomingEntries(any()) } returns
            listOf(UpcomingEntry(1L, 1), UpcomingEntry(2L, 2), UpcomingEntry(1L, 3))
        val queuePreview = shown(home().queuePreview)
        assertEquals(listOf(1L to 1, 2L to 2, 1L to 3), queuePreview.first { it.isNotEmpty() }.entries())

        library.value = library.value.map { it.copy(title = "Renamed") }

        val renamed = queuePreview.first { rows -> rows.isNotEmpty() && rows.all { it.track.title == "Renamed" } }
        assertEquals(listOf(1L to 1, 2L to 2, 1L to 3), renamed.entries())
    }

    @Test
    fun `an upcoming track plays from its own entry, then from its next one, then on its own`() {
        every { queue.skipToQueueItem(3, 1L) } returns true
        home().playUpcoming(UpcomingTrack(track(1L), timelineIndex = 3))
        verify(exactly = 0) { queue.upcomingEntries(Int.MAX_VALUE) }

        every { queue.skipToQueueItem(3, 1L) } returns false
        every { queue.upcomingEntries(Int.MAX_VALUE) } returns listOf(UpcomingEntry(2L, 1), UpcomingEntry(1L, 2))
        home().playUpcoming(UpcomingTrack(track(1L), timelineIndex = 3))
        verify(exactly = 1) { queue.skipToQueueItem(2) }

        every { queue.upcomingEntries(Int.MAX_VALUE) } returns emptyList()
        home().playUpcoming(UpcomingTrack(track(1L), timelineIndex = 3))
        verify(exactly = 1) { queue.playTrack(match { it.id == 1L }, any()) }
    }

    private fun List<UpcomingTrack>.entries() = map { it.track.id to it.timelineIndex }

    private fun track(id: Long) = Track(
        id = id,
        title = "Track $id",
        artist = "Artist",
        duration = 180_000L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 0L,
    )

    private companion object {
        const val LIBRARY_SIZE = 60L
    }
}
