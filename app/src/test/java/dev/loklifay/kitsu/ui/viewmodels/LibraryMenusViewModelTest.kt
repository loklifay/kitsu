package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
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

/** A menu waiting on a collection's tracks must hear that there are none, or it never closes. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryMenusViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val trackOrders = mockk<TrackOrderRepository> {
        every { observeGenre(EMPTY_GENRE, any()) } returns flowOf(TrackOrder(LongArray(0)))
    }
    private val tracks = mockk<TrackRepository> {
        every { getTracksByGenre(EMPTY_GENRE) } returns flowOf(emptyList())
    }
    private val menus = LibraryMenusViewModel(
        folderRepository = mockk(),
        trackRepository = tracks,
        artistRepository = mockk(),
        trackOrders = trackOrders,
        applicationScope = mockk(),
    )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `an empty collection's ids report it empty`() = runTest(dispatcher) {
        val heard = mutableListOf<String>()

        menus.withIds(MenuSubject.OfGenre(EMPTY_GENRE), onEmpty = { heard += "empty" }) { heard += "ids" }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("empty"), heard)
    }

    @Test
    fun `an empty collection's tracks report it empty`() = runTest(dispatcher) {
        val heard = mutableListOf<String>()

        menus.withTracks(MenuSubject.OfGenre(EMPTY_GENRE), onEmpty = { heard += "empty" }) { heard += "tracks" }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("empty"), heard)
    }

    private companion object {
        const val EMPTY_GENRE = "Jazz"
    }
}
