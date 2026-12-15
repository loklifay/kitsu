package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import dev.loklifay.kitsu.data.local.dao.HiddenTrackDao
import dev.loklifay.kitsu.data.local.dao.HiddenTrackRow
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.TrackVisibilityRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The undo toast outlives the hidden list, so its write must not depend on the screen still being open. */
@OptIn(ExperimentalCoroutinesApi::class)
class HiddenTracksViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val visibility = mockk<TrackVisibilityRepository>(relaxed = true)
    private val folders = mockk<FolderRepository>(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun closedScreen(applicationScope: CoroutineScope) = HiddenTracksViewModel(
        visibility = visibility,
        folderRepository = folders,
        hiddenTracks = mockk(relaxed = true),
        applicationScope = applicationScope,
    ).apply { viewModelScope.cancel() }

    @Test
    fun `an undo after leaving the screen hides the tracks again`() = runTest(dispatcher) {
        val hidden = closedScreen(backgroundScope)

        hidden.setHidden(setOf(1L, 2L), hidden = true, kind = HiddenKind.LIBRARY)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { visibility.setHiddenFromLibrary(setOf(1L, 2L), true) }
    }

    @Test
    fun `until the folders are read the list still names the tab its rows came from`() = runTest(dispatcher) {
        val hiddenTracks = mockk<HiddenTrackDao> {
            every { observeHiddenEverywhere(null) } returns flowOf(listOf(HiddenTrackRow(7, "Track", "Artist", null)))
        }
        val read = MutableSharedFlow<List<Folder>>(replay = 1)
        every { folders.observeHidden() } returns read
        val hidden = HiddenTracksViewModel(visibility, folders, hiddenTracks, backgroundScope)

        hidden.list.test {
            assertNull(awaitItem())
            assertEquals(HiddenKind.EVERYWHERE, awaitItem()?.kind)

            hidden.show(HiddenKind.FOLDERS)
            hidden.toggleSelected(7L, HiddenKind.EVERYWHERE)

            assertEquals(HiddenKind.EVERYWHERE, hidden.list.value?.kind)
            assertEquals(emptySet<Long>(), hidden.selectedIds.value)
            read.emit(emptyList())
            assertEquals(HiddenKind.FOLDERS, awaitItem()?.kind)
        }
        // Rows are read on a real dispatcher, which must finish before Main is reset.
        requireNotNull(hidden.viewModelScope.coroutineContext[Job]).cancelAndJoin()
    }

    @Test
    fun `an undo after leaving the screen hides the folders again`() = runTest(dispatcher) {
        val hidden = closedScreen(backgroundScope)

        hidden.setHidden(setOf(7L), hidden = true, kind = HiddenKind.FOLDERS)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { folders.setHidden(7L, true) }
    }
}
