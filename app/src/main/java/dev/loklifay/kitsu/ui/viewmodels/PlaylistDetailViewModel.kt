package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.PlaylistTrackOrder
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.TrackSelection
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.ui.navigation.PlaylistDetailRoute
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.paging.paged
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A regular playlist's screen. A playlist can hold the whole library, so only the shown rows are read. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playlistRepository: PlaylistRepository,
    private val trackRepository: TrackRepository,
    private val trackOrders: TrackOrderRepository,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    val playlistId: Long = savedStateHandle.toRoute<PlaylistDetailRoute>().playlistId

    val playlist: StateFlow<Playlist?> = playlistRepository.getById(playlistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    val trackOrder: StateFlow<PlaylistTrackOrder> = playlist
        .map { PlaylistTrackOrder.decode(it?.sortMode.orEmpty()) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), PlaylistTrackOrder())

    private val filter = MutableStateFlow("")

    /** Null until the first order is read. */
    val order: StateFlow<TrackOrder?> = combine(trackOrder, filter.settledQuery(), ::Pair)
        .flatMapLatest { (sort, query) -> trackOrders.observePlaylistEntries(playlistId, sort, query) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    val pages: Flow<PagingData<TrackEntry>> = order.filterNotNull().paged(trackOrders::rows)

    fun setFilter(query: String) {
        filter.value = query
    }

    fun setTrackOrder(order: PlaylistTrackOrder) {
        viewModelScope.launch { playlistRepository.setSortMode(playlistId, order.encode()) }
    }

    /** Writes the sorted order, unfiltered, as the playlist's own and goes back to showing that. */
    fun applySortedOrder() {
        val sort = trackOrder.value
        viewModelScope.launch {
            val sorted = trackOrders.observePlaylistEntries(playlistId, sort).first()
            sorted.entryIds?.let { playlistRepository.reorderEntries(playlistId, it.asList()) }
            playlistRepository.setSortMode(playlistId, PlaylistTrackOrder().encode())
        }
    }

    fun moveEntry(entryId: Long, anchorEntryId: Long, after: Boolean) {
        viewModelScope.launch { playlistRepository.moveEntry(playlistId, entryId, anchorEntryId, after) }
    }

    /** Removes on the application scope; [onRemoved] gets an undo only when something was removed. */
    fun removeEntries(entryIds: Collection<Long>, onRemoved: (restore: () -> Unit) -> Unit) {
        if (entryIds.isEmpty()) return
        viewModelScope.launchUndoable(
            applicationScope,
            change = { playlistRepository.removeEntries(playlistId, entryIds).takeIf { it.isNotEmpty() } },
            restore = { removed -> playlistRepository.restoreEntries(playlistId, removed) },
            onDone = onRemoved,
        )
    }

    // Not saved with the screen: a playlist picked whole exceeds what saved state carries.
    private val _selectedEntryIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedEntryIds: StateFlow<Set<Long>> = _selectedEntryIds.asStateFlow()

    /**
     * Every picked entry as tracks with their counts: shown ones first in list order, then those a search
     * hides in the playlist's order. A track present twice is picked twice.
     */
    val selection: StateFlow<TrackSelection> = _selectedEntryIds
        .flatMapLatest { picked ->
            if (picked.isEmpty()) {
                flowOf(TrackSelection.EMPTY)
            } else {
                val whole = trackOrder.flatMapLatest { trackOrders.observePlaylistEntries(playlistId, it) }
                combine(order.filterNotNull(), whole) { shown, all -> pickedTracks(shown, all, picked) }
                    .map { ids -> TrackSelection(ids, trackRepository.summarize(ids)) }
            }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), TrackSelection.EMPTY)

    fun toggleSelected(entryId: Long) {
        _selectedEntryIds.update { if (entryId in it) it - entryId else it + entryId }
    }

    fun selectAllShown() {
        val shown = order.value?.entryIds ?: return
        _selectedEntryIds.update { it + shown.asList() }
    }

    fun clearSelection() {
        _selectedEntryIds.value = emptySet()
    }

    /** Every picked entry, the ones a search hides as well, as [selection] has them. */
    fun selectedEntries(): Set<Long> = _selectedEntryIds.value

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}

/** The tracks of [picked] entries: in [shown]'s row order, then those only [whole] holds, in its order. */
internal fun pickedTracks(shown: TrackOrder, whole: TrackOrder, picked: Set<Long>): List<Long> {
    val shownEntries = shown.entryIds ?: return emptyList()
    val first = shownEntries.indices.filter { shownEntries[it] in picked }
    val tracks = first.mapTo(ArrayList()) { shown.ids[it] }
    if (first.size == picked.size) return tracks
    val seen = first.mapTo(HashSet()) { shownEntries[it] }
    val wholeEntries = whole.entryIds ?: return tracks
    wholeEntries.indices
        .filter { wholeEntries[it] in picked && wholeEntries[it] !in seen }
        .mapTo(tracks) { whole.ids[it] }
    return tracks
}
