package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.loklifay.kitsu.domain.model.RemovedEntry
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Removing entries outlives the playlist screen, and its undo toast may only put back what was removed. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistDetailViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val removed = listOf(RemovedEntry(trackId = 3L, position = 0, addedAt = 1L))

    // toRoute reads a stubbed Bundle on the JVM, so the playlist id is not matched.
    private val playlists = mockk<PlaylistRepository>(relaxed = true) {
        coEvery { removeEntries(any(), listOf(10L)) } returns removed
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(applicationScope: CoroutineScope) = PlaylistDetailViewModel(
        savedStateHandle = SavedStateHandle(mapOf("playlistId" to 5L)),
        playlistRepository = playlists,
        trackRepository = mockk(relaxed = true),
        trackOrders = mockk(relaxed = true),
        applicationScope = applicationScope,
    )

    @Test
    fun `leaving the screen mid-removal still removes the entries`() = runTest(dispatcher) {
        val stored = CompletableDeferred<Unit>()
        var removedAll = false
        coEvery { playlists.removeEntries(any(), listOf(10L)) } coAnswers {
            stored.await()
            removedAll = true
            removed
        }
        val playlist = viewModel(backgroundScope)

        playlist.removeEntries(listOf(10L)) {}
        testScheduler.runCurrent()
        playlist.viewModelScope.cancel()
        stored.complete(Unit)
        testScheduler.runCurrent()

        assertTrue(removedAll)
    }

    @Test
    fun `an undo after leaving the screen restores the entries`() = runTest(dispatcher) {
        val playlist = viewModel(backgroundScope)
        var undo: (() -> Unit)? = null

        playlist.removeEntries(listOf(10L)) { undo = it }
        testScheduler.runCurrent()
        playlist.viewModelScope.cancel()
        checkNotNull(undo).invoke()
        testScheduler.runCurrent()

        coVerify(exactly = 1) { playlists.restoreEntries(any(), removed) }
    }

    @Test
    fun `nothing removed offers no undo`() = runTest(dispatcher) {
        coEvery { playlists.removeEntries(any(), listOf(10L)) } returns emptyList()
        val playlist = viewModel(backgroundScope)
        var undo: (() -> Unit)? = null

        playlist.removeEntries(listOf(10L)) { undo = it }
        testScheduler.runCurrent()

        assertNull(undo)
    }
}
