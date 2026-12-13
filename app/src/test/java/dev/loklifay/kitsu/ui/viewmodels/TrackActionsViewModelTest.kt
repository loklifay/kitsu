package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.viewModelScope
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.repository.TrackVisibilityRepository
import io.mockk.coEvery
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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** A selection bar's undo toast outlives the list it came from, so its write must not need the screen. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackActionsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val tracks = mockk<TrackRepository>(relaxed = true)
    private val visibility = mockk<TrackVisibilityRepository>(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun screen(applicationScope: CoroutineScope) = TrackActionsViewModel(
        trackRepository = tracks,
        visibility = visibility,
        artistRepository = mockk(relaxed = true),
        trackStatsDao = mockk(relaxed = true),
        hapticService = mockk(relaxed = true),
        preferences = mockk(relaxed = true),
        applicationScope = applicationScope,
    )

    private fun closedScreen(applicationScope: CoroutineScope) =
        screen(applicationScope).apply { viewModelScope.cancel() }

    @Test
    fun `an undo after leaving the screen shows the hidden tracks again`() = runTest(dispatcher) {
        val actions = closedScreen(backgroundScope)

        actions.setHidden(listOf(1L, 2L), hidden = false)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { visibility.setHidden(listOf(1L, 2L), false) }
    }

    @Test
    fun `an undo after leaving the screen puts the favourites back`() = runTest(dispatcher) {
        coEvery { tracks.setFavorites(any(), any()) } returns listOf(3L)
        val actions = closedScreen(backgroundScope)

        actions.setFavorites(listOf(3L), favorite = true)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { tracks.setFavorites(listOf(3L), true) }
    }

    @Test
    fun `a library undo after leaving the screen returns the track`() = runTest(dispatcher) {
        val actions = closedScreen(backgroundScope)

        actions.setHiddenFromLibrary(5L, hidden = false)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { visibility.setHiddenFromLibrary(5L, false) }
    }

    @Test
    fun `a selection whose tracks are all gone reports it empty`() = runTest(dispatcher) {
        coEvery { tracks.getByIds(listOf(7L)) } returns emptyList()
        var empty = 0
        var loaded: List<Track>? = null

        screen(backgroundScope).withTracks(listOf(7L, 7L), onEmpty = { empty++ }) { loaded = it }
        testScheduler.advanceUntilIdle()

        assertEquals(1, empty)
        assertNull(loaded)
    }
}
