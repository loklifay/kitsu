package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.viewModelScope
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.TrackVisibilityRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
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

        hidden.setTracksHidden(setOf(1L, 2L), hidden = true, kind = HiddenKind.LIBRARY)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { visibility.setHiddenFromLibrary(setOf(1L, 2L), true) }
    }

    @Test
    fun `an undo after leaving the screen hides the folders again`() = runTest(dispatcher) {
        val hidden = closedScreen(backgroundScope)

        hidden.setFoldersHidden(setOf(7L), hidden = true)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { folders.setHidden(7L, true) }
    }
}
