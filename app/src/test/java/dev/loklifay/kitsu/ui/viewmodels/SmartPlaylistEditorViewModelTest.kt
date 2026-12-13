package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.CollectionIcon
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** A save writes the form as it was at the tap; whatever is edited while it is written stays in the editor. */
@OptIn(ExperimentalCoroutinesApi::class)
class SmartPlaylistEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val write = CompletableDeferred<Unit>()
    private val repository = mockk<PlaylistRepository>(relaxed = true) {
        every { getById(PLAYLIST_ID) } returns flowOf(
            Playlist(id = PLAYLIST_ID, name = "Rock", isSmart = true, smartRules = ROCK, icon = "heart"),
        )
        coEvery { updateSmartPlaylistRules(any(), any()) } coAnswers { write.await() }
        coEvery { createSmartPlaylist(any(), any()) } coAnswers {
            write.await()
            CREATED_ID
        }
    }
    private val viewModel by lazy {
        SmartPlaylistEditorViewModel(repository, mockk(relaxed = true), mockk(relaxed = true))
    }
    private val saved = mutableListOf<Long>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.opened(playlistId: Long) {
        backgroundScope.launch { viewModel.hasChanges.collect {} }
        viewModel.load(playlistId)
        runCurrent()
    }

    @Test
    fun `edits made while the save is written are kept in the open editor`() = runTest(dispatcher) {
        opened(PLAYLIST_ID)
        viewModel.setName("Rock classics")

        viewModel.save(PLAYLIST_ID) { saved += it }
        runCurrent()
        viewModel.setName("Jazz")
        viewModel.setIcon(CollectionIcon.STAR)
        viewModel.updateRules(JAZZ)
        write.complete(Unit)
        advanceUntilIdle()

        coVerify { repository.updatePlaylistInfo(PLAYLIST_ID, "Rock classics", null) }
        coVerify { repository.updateSmartPlaylistRules(PLAYLIST_ID, ROCK) }
        coVerify { repository.setIcon(PLAYLIST_ID, "heart") }
        assertEquals(emptyList<Long>(), saved)
        assertTrue(viewModel.hasChanges.value)
    }

    @Test
    fun `a save with nothing edited meanwhile closes the editor once`() = runTest(dispatcher) {
        opened(PLAYLIST_ID)
        viewModel.setName("Rock classics")

        viewModel.save(PLAYLIST_ID) { saved += it }
        write.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(PLAYLIST_ID), saved)
        assertEquals(false, viewModel.hasChanges.value)
    }

    @Test
    fun `a new playlist saved again updates the one its first save created`() = runTest(dispatcher) {
        opened(0)
        viewModel.setName("Rock")
        viewModel.updateRules(ROCK)

        viewModel.save(0) { saved += it }
        runCurrent()
        viewModel.setName("Rock classics")
        write.complete(Unit)
        advanceUntilIdle()
        viewModel.save(0) { saved += it }
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.createSmartPlaylist(any(), any()) }
        coVerify { repository.updatePlaylistInfo(CREATED_ID, "Rock classics", null) }
        assertEquals(listOf(CREATED_ID), saved)
    }

    private companion object {
        const val PLAYLIST_ID = 7L
        const val CREATED_ID = 9L
        val ROCK = SmartPlaylistRuleGroup(limit = 50)
        val JAZZ = SmartPlaylistRuleGroup(limit = 25)
    }
}
