package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import dev.loklifay.kitsu.domain.model.SearchResults
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import dev.loklifay.kitsu.domain.service.SearchFilter
import dev.loklifay.kitsu.domain.service.SearchService
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The search field restores its own text after process death, and the view model must answer that same query.
 * A cleared history stays hidden until its last pending clear settles.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val hiddenUpTo = slot<Long>()
    private val wholeHistory = listOf("searched before", "searched after")
    private val searchService = mockk<SearchService>(relaxed = true) {
        every { search(any(), any(), any()) } returns flowOf(SearchResults())
        every { getRecentSearches(capture(hiddenUpTo), any()) } answers {
            flowOf(if (hiddenUpTo.captured == Long.MIN_VALUE) wholeHistory else wholeHistory.drop(1))
        }
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(applicationScope: CoroutineScope, savedState: SavedStateHandle = SavedStateHandle()) =
        SearchViewModel(
            searchService = searchService,
            trackRepository = mockk(relaxed = true),
            trackOrders = mockk(relaxed = true),
            applicationScope = applicationScope,
            savedStateHandle = savedState,
        )

    private fun TestScope.subscribe(viewModel: SearchViewModel) {
        backgroundScope.launch { viewModel.searchState.collect {} }
    }

    @Test
    fun `a restored query is searched without typing`() = runTest(dispatcher) {
        val restored = viewModel(
            backgroundScope,
            SavedStateHandle(
                mapOf(
                    "query" to "abc",
                    "filter" to SearchFilter.ALBUMS,
                ),
            ),
        )
        subscribe(restored)
        testScheduler.advanceUntilIdle()

        assertEquals("abc", restored.searchState.value.query)
        verify { searchService.search("abc", SearchFilter.ALBUMS, any()) }
    }

    @Test
    fun `a typed query and filter are kept for the next instance`() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        val first = viewModel(backgroundScope, savedState)

        first.updateQuery("kavinsky")
        first.setFilter(SearchFilter.TRACKS)

        val next = viewModel(backgroundScope, SavedStateHandle(savedState.keys().associateWith { savedState[it] }))
        assertEquals("kavinsky", next.query.value)
        assertEquals(SearchFilter.TRACKS, next.filter.value)
    }

    @Test
    fun `the filters' choices are known only once both are read`() = runTest(dispatcher) {
        val genres = listOf(GenreWithCount("Rock", 3))
        val years = MutableSharedFlow<IntRange?>()
        every { searchService.getGenresWithCount() } returns flowOf(genres)
        every { searchService.observeYearRange() } returns years
        val search = viewModel(backgroundScope)
        backgroundScope.launch { search.filterFacets.collect {} }
        testScheduler.runCurrent()
        assertNull(search.filterFacets.value)

        years.emit(null)
        testScheduler.runCurrent()
        assertEquals(FilterFacets(genres, years = null), search.filterFacets.value)
    }

    @Test
    fun `a commit deletes only what was searched up to its clear`() = runTest(dispatcher) {
        val search = viewModel(backgroundScope)
        backgroundScope.launch { search.recentSearches.collect {} }
        testScheduler.runCurrent()

        val (commit, _) = search.clearHistory()
        testScheduler.runCurrent()
        val clearedAt = hiddenUpTo.captured
        assertEquals(listOf("searched after"), search.recentSearches.value)

        commit()
        testScheduler.runCurrent()

        coVerify(exactly = 1) { searchService.clearSearchHistory(clearedAt) }
        assertEquals(wholeHistory, search.recentSearches.value)
    }

    @Test
    fun `the first of two clears to commit leaves the history hidden`() = runTest(dispatcher) {
        val search = viewModel(backgroundScope)
        backgroundScope.launch { search.recentSearches.collect {} }
        testScheduler.runCurrent()
        val (firstCommit, _) = search.clearHistory()
        val (secondCommit, _) = search.clearHistory()

        firstCommit()
        testScheduler.runCurrent()
        assertEquals(listOf("searched after"), search.recentSearches.value)

        secondCommit()
        testScheduler.runCurrent()
        assertEquals(wholeHistory, search.recentSearches.value)
    }
}
