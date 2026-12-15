package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.viewModelScope
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Adding picked tracks outlives the picker, which usually closes as soon as the undo toast is up. */
@OptIn(ExperimentalCoroutinesApi::class)
class AddTracksViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val playlists = mockk<PlaylistRepository>(relaxed = true) {
        coEvery { addTracksToPlaylist(PLAYLIST_ID, listOf(1L, 2L)) } returns listOf(100L, 101L)
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun picked(applicationScope: CoroutineScope) = AddTracksViewModel(
        trackRepository = mockk(relaxed = true),
        trackOrders = mockk(relaxed = true),
        albumRepository = mockk(relaxed = true),
        artistRepository = mockk(relaxed = true),
        folderRepository = mockk(relaxed = true),
        playlistRepository = playlists,
        applicationScope = applicationScope,
    ).apply { selectAll(listOf(1L, 2L)) }

    @Test
    fun `leaving the picker mid-write still adds the tracks`() = runTest(dispatcher) {
        val stored = CompletableDeferred<Unit>()
        var addedAll = false
        coEvery { playlists.addTracksToPlaylist(PLAYLIST_ID, listOf(1L, 2L)) } coAnswers {
            stored.await()
            addedAll = true
            listOf(100L, 101L)
        }
        val adding = picked(backgroundScope)

        adding.addSelected(PLAYLIST_ID) { _, _ -> }
        testScheduler.runCurrent()
        adding.viewModelScope.cancel()
        stored.complete(Unit)
        testScheduler.runCurrent()

        assertTrue(addedAll)
    }

    @Test
    fun `an undo after leaving the picker removes the added entries`() = runTest(dispatcher) {
        val adding = picked(backgroundScope)
        var undo: (() -> Unit)? = null

        adding.addSelected(PLAYLIST_ID) { _, offered -> undo = offered }
        testScheduler.runCurrent()
        adding.viewModelScope.cancel()
        checkNotNull(undo).invoke()
        testScheduler.runCurrent()

        coVerify(exactly = 1) { playlists.removeEntries(PLAYLIST_ID, listOf(100L, 101L)) }
    }

    @Test
    fun `a second tap during the write adds nothing more`() = runTest(dispatcher) {
        val stored = CompletableDeferred<Unit>()
        coEvery { playlists.addTracksToPlaylist(PLAYLIST_ID, listOf(1L, 2L)) } coAnswers {
            stored.await()
            listOf(100L, 101L)
        }
        val adding = picked(backgroundScope)

        adding.addSelected(PLAYLIST_ID) { _, _ -> }
        testScheduler.runCurrent()
        adding.addSelected(PLAYLIST_ID) { _, _ -> }
        stored.complete(Unit)
        testScheduler.runCurrent()

        coVerify(exactly = 1) { playlists.addTracksToPlaylist(any(), any()) }
    }

    @Test
    fun `tracks that left the library before the write are not counted and offer no undo`() = runTest(dispatcher) {
        coEvery { playlists.addTracksToPlaylist(PLAYLIST_ID, listOf(1L, 2L)) } returns emptyList()
        val adding = picked(backgroundScope)
        var reported: Pair<Int, (() -> Unit)?>? = null

        adding.addSelected(PLAYLIST_ID) { count, undo -> reported = count to undo }
        testScheduler.runCurrent()

        assertEquals(0 to null, reported)
        assertTrue(adding.selected.value.isEmpty())
    }

    @Test
    fun `tracks picked during the write stay selected`() = runTest(dispatcher) {
        val stored = CompletableDeferred<Unit>()
        coEvery { playlists.addTracksToPlaylist(PLAYLIST_ID, listOf(1L, 2L)) } coAnswers {
            stored.await()
            listOf(100L, 101L)
        }
        val adding = picked(backgroundScope)
        var reported = -1

        adding.addSelected(PLAYLIST_ID) { count, _ -> reported = count }
        testScheduler.runCurrent()
        adding.toggle(3L)
        stored.complete(Unit)
        testScheduler.runCurrent()

        assertEquals(2, reported)
        assertEquals(setOf(3L), adding.selected.value)
    }

    private companion object {
        const val PLAYLIST_ID = 9L
    }
}
