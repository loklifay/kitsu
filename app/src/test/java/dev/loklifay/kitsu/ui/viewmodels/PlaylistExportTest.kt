package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import app.cash.turbine.test
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.RuleSortField
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.PlaylistExportService
import dev.loklifay.kitsu.domain.service.PlaylistFormat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The system file picker may outlive the process: an export comes back with an id and reads the playlist anew. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistExportTest {

    private val dispatcher = StandardTestDispatcher()
    private val playlists = mockk<PlaylistRepository>(relaxed = true)
    private val exportService = mockk<PlaylistExportService>(relaxed = true)
    private val uri = mockk<Uri>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = PlaylistViewModel(
        playlistRepository = playlists,
        trackRepository = mockk(relaxed = true),
        preferencesRepository = mockk(relaxed = true),
        exportService = exportService,
        coverService = mockk(relaxed = true),
        shortcutService = mockk(relaxed = true),
        pendingDeletions = mockk(relaxed = true),
        statisticsService = mockk(relaxed = true),
        trackOrders = mockk(relaxed = true),
        applicationScope = mockk(relaxed = true),
    )

    @Test
    fun `a smart playlist is exported by the rules it has now`() = runTest(dispatcher) {
        val currentRules = SmartPlaylistRuleGroup(sortField = RuleSortField.TITLE)
        val tracks = listOf(mockk<Track>())
        every { playlists.getById(7L) } returns flowOf(
            Playlist(id = 7L, name = "Smart", isSmart = true, smartRules = currentRules),
        )
        coEvery { playlists.evaluateSmartPlaylist(currentRules) } returns tracks
        val playlistViewModel = viewModel()

        playlistViewModel.events.test {
            playlistViewModel.exportById(7L, uri, PlaylistFormat.M3U8)

            assertEquals(PlaylistEvent.ExportSuccess, awaitItem())
        }
        coVerify(exactly = 1) { exportService.exportTracks(tracks, uri, PlaylistFormat.M3U8) }
    }

    @Test
    fun `a playlist deleted while the file was chosen is reported, not written`() = runTest(dispatcher) {
        every { playlists.getById(7L) } returns flowOf(null)
        val playlistViewModel = viewModel()

        playlistViewModel.events.test {
            playlistViewModel.exportById(7L, uri, PlaylistFormat.M3U)

            assertEquals(PlaylistEvent.Error(R.string.playlist_export_missing), awaitItem())
        }
        coVerify(exactly = 0) { exportService.exportTracks(any(), any(), any()) }
        coVerify(exactly = 0) { exportService.exportPlaylist(any(), any(), any()) }
    }
}
