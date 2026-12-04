package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.SearchResults
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.SearchFilter
import dev.loklifay.kitsu.domain.service.SearchService
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The results on screen and the query they answer, which trails the typed one by the debounce. */
data class SearchState(val query: String = "", val results: SearchResults = SearchResults())

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchService: SearchService,
    private val trackRepository: TrackRepository,
    private val trackOrders: TrackOrderRepository,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    suspend fun trackById(id: Long): Track? = trackRepository.getById(id).first()

    // Saved with the screen's own rememberSaveable text, so both come back together after process death.
    private val _query = savedStateHandle.getMutableStateFlow(QUERY_KEY, "")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _filter = savedStateHandle.getMutableStateFlow(FILTER_KEY, SearchFilter.ALL)
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()

    private val _advancedFilters = MutableStateFlow(AdvancedSearchFilters())
    val advancedFilters: StateFlow<AdvancedSearchFilters> = _advancedFilters.asStateFlow()

    val genresWithCount: StateFlow<List<GenreWithCount>> = searchService.getGenresWithCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The years the library's tags span, for the year filter's ends; null when no track has a year. */
    val yearRange: StateFlow<IntRange?> = searchService.observeYearRange()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    val searchState: StateFlow<SearchState> = combine(
        _query.debounce(SEARCH_DEBOUNCE_MS),
        _filter,
        _advancedFilters,
    ) { query, filter, advanced ->
        Triple(query, filter, advanced)
    }.flatMapLatest { (query, filter, advanced) ->
        searchService.search(query, filter, advanced).map { SearchState(query.trim(), it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SearchState())

    /** When each clear still under its undo toast was made; the history up to the latest stays hidden. */
    private val pendingClears = MutableStateFlow(emptyList<Long>())

    val recentSearches: StateFlow<List<String>> = pendingClears
        .map { clears -> clears.maxOrNull() ?: Long.MIN_VALUE }
        .distinctUntilChanged()
        .flatMapLatest { hiddenUpTo -> searchService.getRecentSearches(after = hiddenUpTo) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val popularArtists: StateFlow<List<Artist>> = searchService.getPopularArtists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val popularComposers: StateFlow<List<ComposerWithCount>> = searchService.getPopularComposers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** A composer's tracks in every spelling, album by album, as their screen plays them. */
    suspend fun composerIds(composer: String): LongArray = trackOrders.observeComposer(composer).first().ids

    fun updateQuery(query: String) {
        _query.value = query
    }

    fun setFilter(filter: SearchFilter) {
        _filter.value = filter
    }

    fun submitSearch() {
        val current = _query.value.trim()
        if (current.isNotBlank()) {
            viewModelScope.launch {
                searchService.saveSearch(current)
            }
        }
    }

    fun deleteHistoryItem(query: String) {
        viewModelScope.launch {
            searchService.deleteSearchEntry(query)
        }
    }

    /**
     * Hides the history at once and returns what settles it: `commit` deletes what was searched up to now, `undo`
     * shows it again. Both run on the application scope; the toast may outlive this screen.
     */
    fun clearHistory(): Pair<() -> Unit, () -> Unit> {
        val clearedAt = System.currentTimeMillis()
        pendingClears.update { it + clearedAt }
        var settled = false
        val commit = {
            if (!settled) {
                settled = true
                applicationScope.launch {
                    searchService.clearSearchHistory(clearedAt)
                    pendingClears.update { it - clearedAt }
                }
            }
        }
        val undo = {
            if (!settled) {
                settled = true
                pendingClears.update { it - clearedAt }
            }
        }
        return commit to undo
    }

    fun deactivateSearch() {
        _query.value = ""
        _filter.value = SearchFilter.ALL
        _advancedFilters.value = AdvancedSearchFilters()
    }

    fun updateAdvancedFilters(filters: AdvancedSearchFilters) {
        _advancedFilters.value = filters
    }

    /** How many tracks the typed query would find under [filters], for the filter sheet's live count. */
    suspend fun countMatches(filters: AdvancedSearchFilters): Int =
        searchService.countTrackMatches(_query.value, filters)

    fun setListening(listening: Boolean) {
        _isListening.value = listening
    }

    /** The recogniser's final answer; partial ones go through [updateQuery]. */
    fun onVoiceResult(text: String) {
        _query.value = text
        _isListening.value = false
        submitSearch()
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
        const val QUERY_KEY = "query"
        const val FILTER_KEY = "filter"
    }
}
