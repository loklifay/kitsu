package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.dao.HiddenTrackDao
import dev.loklifay.kitsu.data.local.dao.HiddenTrackRow
import dev.loklifay.kitsu.data.search.toCaseFoldingGlob
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.TrackVisibilityRepository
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The ways something is put away: a track out of the whole app, a track only out of the all-tracks
 * list, or a folder out of the folder tree (its tracks stay everywhere else).
 */
enum class HiddenKind { EVERYWHERE, LIBRARY, FOLDERS }

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class HiddenTracksViewModel @Inject constructor(
    private val visibility: TrackVisibilityRepository,
    private val folderRepository: FolderRepository,
    private val hiddenTracks: HiddenTrackDao,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val _kind = MutableStateFlow(HiddenKind.EVERYWHERE)
    val kind: StateFlow<HiddenKind> = _kind.asStateFlow()

    private val query = MutableStateFlow("")
    private val settledQuery: Flow<String> = query.settledQuery()

    /**
     * The open tab's rows; null until read, and the previous tab's until the new ones are.
     * Tracks are filtered in SQL, the few hidden folders in Kotlin, by path as well as name.
     */
    val list: StateFlow<HiddenList?> = combine(_kind, settledQuery, ::Pair)
        .flatMapLatest { (kind, query) ->
            val glob = query.trim().takeIf { it.isNotEmpty() }?.let { "*" + it.toCaseFoldingGlob() + "*" }
            val rows = when (kind) {
                HiddenKind.EVERYWHERE -> hiddenTracks.observeHiddenEverywhere(glob).map { it.map(::trackRow) }

                HiddenKind.LIBRARY -> hiddenTracks.observeHiddenFromLibrary(glob).map { it.map(::trackRow) }

                HiddenKind.FOLDERS -> folderRepository.observeHidden().map { folders ->
                    folders.narrowedBy(query) { folder, text ->
                        folder.matchesFilter(text) || folder.path.contains(text, ignoreCase = true)
                    }.map { HiddenRow(it.id, it.name, it.path, null) }
                }
            }
            rows.map { HiddenList(kind, it) }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())

    /** Not in saved state: "select all" over a large hidden library exceeds what a Bundle takes. */
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    /** Ignored for a row of a tab already left. */
    fun toggleSelected(id: Long, kind: HiddenKind) {
        if (kind == _kind.value) _selectedIds.update { if (id in it) it - id else it + id }
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun show(kind: HiddenKind) {
        clearSelection()
        _kind.value = kind
    }

    fun setQuery(text: String) {
        query.value = text
    }

    /** [hidden] true is the undo. */
    fun setHidden(ids: Collection<Long>, hidden: Boolean, kind: HiddenKind) {
        applicationScope.launch {
            when (kind) {
                HiddenKind.EVERYWHERE -> visibility.setHidden(ids, hidden)
                HiddenKind.LIBRARY -> visibility.setHiddenFromLibrary(ids, hidden)
                HiddenKind.FOLDERS -> ids.forEach { folderRepository.setHidden(it, hidden) }
            }
        }
    }

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}

class HiddenList(val kind: HiddenKind, val rows: List<HiddenRow>)

/** One row of the hidden list, whether a track ([subtitle] is its artist, blank when unknown) or a folder. */
class HiddenRow(val id: Long, val title: String, val subtitle: String, val artworkUri: String?)

private fun trackRow(row: HiddenTrackRow) = HiddenRow(row.id, row.title, row.artist, row.artworkUri)
