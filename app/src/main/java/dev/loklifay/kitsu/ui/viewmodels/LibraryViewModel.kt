package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.AlbumSortMode
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.ArtistSortMode
import dev.loklifay.kitsu.domain.model.ComposerSortMode
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.FolderNode
import dev.loklifay.kitsu.domain.model.FolderSortMode
import dev.loklifay.kitsu.domain.model.GenreSortMode
import dev.loklifay.kitsu.domain.model.LibrarySort
import dev.loklifay.kitsu.domain.model.ScanProgress
import dev.loklifay.kitsu.domain.model.SortDirection
import dev.loklifay.kitsu.domain.model.TrackGrouping
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.TrackSelection
import dev.loklifay.kitsu.domain.model.TrackSortMode
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.MediaScannerService
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.paging.paged
import javax.inject.Inject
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val trackRepository: TrackRepository,
    private val trackOrders: TrackOrderRepository,
    private val albumRepository: AlbumRepository,
    private val artistRepository: ArtistRepository,
    private val folderRepository: FolderRepository,
    private val mediaScannerService: MediaScannerService,
    private val userPreferencesRepository: UserPreferencesRepository,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    // Each tab's order is persisted; a mode starts in its natural direction when picked.
    val trackSort: StateFlow<LibrarySort<TrackSortMode>> =
        storedSort(PreferenceKeys.LIBRARY_SORT_TRACKS, TrackSortMode.TITLE, TrackSortMode::natural)
    val albumSort: StateFlow<LibrarySort<AlbumSortMode>> =
        storedSort(PreferenceKeys.LIBRARY_SORT_ALBUMS, AlbumSortMode.NAME, AlbumSortMode::natural)
    val artistSort: StateFlow<LibrarySort<ArtistSortMode>> =
        storedSort(PreferenceKeys.LIBRARY_SORT_ARTISTS, ArtistSortMode.NAME, ArtistSortMode::natural)
    val folderSort: StateFlow<LibrarySort<FolderSortMode>> =
        storedSort(PreferenceKeys.LIBRARY_SORT_FOLDERS, FolderSortMode.NAME, FolderSortMode::natural)
    val genreSort: StateFlow<LibrarySort<GenreSortMode>> =
        storedSort(PreferenceKeys.LIBRARY_SORT_GENRES, GenreSortMode.NAME, GenreSortMode::natural)

    val composerSort: StateFlow<LibrarySort<ComposerSortMode>> =
        storedSort(PreferenceKeys.LIBRARY_SORT_COMPOSERS, ComposerSortMode.NAME, ComposerSortMode::natural)

    /** Albums as a grid of covers or as compact rows. */
    val albumsGridView: StateFlow<Boolean> = userPreferencesRepository.appearancePreferences
        .map { it.albumsGridView }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), true)

    /** The folders tab as a tree of roots, or as every folder in one flat list. */
    val foldersAsTree: StateFlow<Boolean> = userPreferencesRepository
        .preferenceFlow(PreferenceKeys.FOLDERS_AS_TREE, false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), false)

    /** Null lists the tracks whole, in [trackSort]'s order. */
    val grouping: StateFlow<TrackGrouping?> = userPreferencesRepository
        .preferenceFlow(PreferenceKeys.LIBRARY_GROUPING, "")
        .map { stored -> TrackGrouping.entries.firstOrNull { it.name == stored } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    fun toggleAlbumsGridView() {
        viewModelScope.launch {
            userPreferencesRepository.updatePreference(PreferenceKeys.ALBUMS_GRID_VIEW, !albumsGridView.value)
        }
    }

    fun setFoldersAsTree(tree: Boolean) {
        viewModelScope.launch { userPreferencesRepository.updatePreference(PreferenceKeys.FOLDERS_AS_TREE, tree) }
    }

    fun setGrouping(grouping: TrackGrouping?) {
        viewModelScope.launch {
            userPreferencesRepository.updatePreference(PreferenceKeys.LIBRARY_GROUPING, grouping?.name.orEmpty())
        }
    }

    val trackCount: StateFlow<Int> = trackRepository.getLibraryTrackCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), 0)

    val albums: StateFlow<List<Album>> = albumSort
        .flatMapLatest { albumRepository.getAllSorted(it.mode, it.descending) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    val albumCount: StateFlow<Int> = albumRepository.getAlbumCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), 0)

    val artists: StateFlow<List<Artist>> = artistSort
        .flatMapLatest { artistRepository.getAllSorted(it.mode, it.descending) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    val artistCount: StateFlow<Int> = artistRepository.getArtistCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), 0)

    val folders: StateFlow<List<Folder>> = folderSort
        .flatMapLatest { folderRepository.getVisibleSorted(it.mode, it.descending) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    val folderCovers: StateFlow<Map<Long, String>> = folderRepository.observeFlatCovers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyMap())

    val folderCount: StateFlow<Int> = folderRepository.getVisibleFolderCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), 0)

    /**
     * The tree's top level: a handful of volumes and their first folders.
     * Orders other than by name are applied here, outside the recursive SQL that builds the nodes.
     */
    val folderRoots: StateFlow<List<FolderNode>> = folderRepository.observeRoots()
        .combine(folderSort) { roots, sort -> roots.sortedByFolderSort(sort) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    // A few hundred rows at most, and the genre column has no sort key: ordered here, with the key
    // folded in Kotlin because SQLite's own case folding stops at ASCII.
    val genres: StateFlow<List<GenreWithCount>> = trackRepository.getGenresWithCount()
        .combine(genreSort) { all, sort -> all.sortedByGenreSort(sort) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    // Composer tags are split in Kotlin, so their list is counted and ordered here as genres are.
    val composers: StateFlow<List<ComposerWithCount>> = trackRepository.getComposersWithCount()
        .combine(composerSort) { all, sort -> all.sortedByComposerSort(sort) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    private val _filterQuery = MutableStateFlow("")
    val filterQuery: StateFlow<String> = _filterQuery.asStateFlow()

    private val settledQuery: Flow<String> = _filterQuery.settledQuery()

    /**
     * The all-tracks tab without its rows, narrowed by the query in SQL. The order survives the filter
     * because the alphabet rail indexes by it. Null until the first order is read.
     */
    val trackOrder: StateFlow<TrackOrder?> = combine(trackSort, grouping, settledQuery, ::Triple)
        .flatMapLatest { (sort, grouping, query) ->
            if (grouping == null) {
                trackOrders.observeLibrary(sort, query)
            } else {
                trackOrders.observeLibraryGrouped(grouping, query)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    /** The rows of [trackOrder], a page at a time. */
    val trackPages: Flow<PagingData<TrackEntry>> = trackOrder.filterNotNull().paged(trackOrders::rows)

    private val _selectedTrackIds = MutableStateFlow<Set<Long>>(emptySet())

    /**
     * Not saved with the screen: picking the whole library is 100 000 ids, more than saved instance state carries.
     */
    val selectedTrackIds: StateFlow<Set<Long>> = _selectedTrackIds.asStateFlow()

    /**
     * The picked tracks in list order with their counts, never their rows. Resolved against the library, not the
     * filtered order, so narrowing the search keeps the picks; recounted on every new order.
     */
    val selection: StateFlow<TrackSelection> = _selectedTrackIds
        .flatMapLatest { picked ->
            if (picked.isEmpty()) {
                flowOf(TrackSelection.EMPTY)
            } else {
                trackOrder.filterNotNull()
                    .map { order -> order.pickedFirst(picked) }
                    .map { ids -> TrackSelection(ids, trackRepository.summarize(ids)) }
            }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), TrackSelection.EMPTY)

    fun toggleSelected(trackId: Long) {
        _selectedTrackIds.update { if (trackId in it) it - trackId else it + trackId }
    }

    fun selectAllShown() {
        val order = trackOrder.value ?: return
        _selectedTrackIds.update { it + order.ids.toSet() }
    }

    fun clearSelection() {
        _selectedTrackIds.value = emptySet()
    }

    val displayAlbums: StateFlow<List<Album>> = filtered(albums, Album::matchesFilter)

    val displayArtists: StateFlow<List<Artist>> = filtered(artists, Artist::matchesFilter)

    val displayFolders: StateFlow<List<Folder>> = filtered(folders, Folder::matchesFilter)

    val displayGenres: StateFlow<List<GenreWithCount>> = filtered(genres, GenreWithCount::matchesFilter)

    val displayComposers: StateFlow<List<ComposerWithCount>> = filtered(composers, ComposerWithCount::matchesFilter)

    /** [source] narrowed by [settledQuery], off the main thread. */
    private fun <T> filtered(source: StateFlow<List<T>>, matches: (T, String) -> Boolean): StateFlow<List<T>> =
        combine(source, settledQuery) { items, query ->
            items.narrowedBy(query, matches)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    val scanProgress: StateFlow<ScanProgress> = mediaScannerService.scanProgress

    fun setTrackSort(mode: TrackSortMode, direction: SortDirection? = null) =
        writeSort(PreferenceKeys.LIBRARY_SORT_TRACKS, LibrarySort(mode, direction ?: mode.natural))

    fun setAlbumSort(mode: AlbumSortMode, direction: SortDirection? = null) =
        writeSort(PreferenceKeys.LIBRARY_SORT_ALBUMS, LibrarySort(mode, direction ?: mode.natural))

    fun setArtistSort(mode: ArtistSortMode, direction: SortDirection? = null) =
        writeSort(PreferenceKeys.LIBRARY_SORT_ARTISTS, LibrarySort(mode, direction ?: mode.natural))

    fun setFolderSort(mode: FolderSortMode, direction: SortDirection? = null) =
        writeSort(PreferenceKeys.LIBRARY_SORT_FOLDERS, LibrarySort(mode, direction ?: mode.natural))

    fun setGenreSort(mode: GenreSortMode, direction: SortDirection? = null) =
        writeSort(PreferenceKeys.LIBRARY_SORT_GENRES, LibrarySort(mode, direction ?: mode.natural))

    fun setComposerSort(mode: ComposerSortMode, direction: SortDirection? = null) =
        writeSort(PreferenceKeys.LIBRARY_SORT_COMPOSERS, LibrarySort(mode, direction ?: mode.natural))

    private fun writeSort(key: Preferences.Key<String>, sort: LibrarySort<*>) {
        viewModelScope.launch { userPreferencesRepository.updatePreference(key, sort.encode()) }
    }

    private inline fun <reified M : Enum<M>> storedSort(
        key: Preferences.Key<String>,
        defaultMode: M,
        crossinline natural: (M) -> SortDirection,
    ): StateFlow<LibrarySort<M>> {
        val default = LibrarySort(defaultMode, natural(defaultMode))
        return userPreferencesRepository.preferenceFlow(key, "")
            .map { LibrarySort.decode(it, default) }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), default)
    }

    fun setFilterQuery(query: String) {
        _filterQuery.value = query
    }

    fun scanLibrary() = MediaScanWorker.enqueueUserScan(appContext)

    /** Stops the running scan; what it already stored stays. */
    fun cancelScan() {
        MediaScanWorker.cancelScan(appContext)
        mediaScannerService.cancelScan()
    }
}

/** Siblings of the tree in the folders tab's order; the recursive SQL hands them over by name. */
internal fun List<FolderNode>.sortedByFolderSort(sort: LibrarySort<FolderSortMode>): List<FolderNode> {
    val byName = compareBy<Keyed<FolderNode>> { it.key }
    val ordered = when (sort.mode) {
        FolderSortMode.NAME -> byName
        FolderSortMode.DATE -> compareBy<Keyed<FolderNode>> { it.item.dateModified }.then(byName)
        FolderSortMode.TRACK_COUNT -> compareBy<Keyed<FolderNode>> { it.item.branchTrackCount }.then(byName)
    }.let { sortedByKey({ it.folder.name }, it) }
    return if (sort.descending) ordered.asReversed() else ordered
}

/** By COMPOSERSORT where the composer has one, so "Bach, Johann Sebastian" files under B. */
internal fun List<ComposerWithCount>.sortedByComposerSort(
    sort: LibrarySort<ComposerSortMode>,
): List<ComposerWithCount> {
    val byName = compareBy<Keyed<ComposerWithCount>> { it.key }
    val ordered = when (sort.mode) {
        ComposerSortMode.NAME -> byName
        ComposerSortMode.TRACK_COUNT -> compareBy<Keyed<ComposerWithCount>> { it.item.trackCount }.then(byName)
    }.let { sortedByKey({ it.sortName ?: it.name }, it) }
    return if (sort.descending) ordered.reversed() else ordered
}

internal fun List<GenreWithCount>.sortedByGenreSort(sort: LibrarySort<GenreSortMode>): List<GenreWithCount> {
    val byName = compareBy<Keyed<GenreWithCount>> { it.key }
    val ordered = when (sort.mode) {
        GenreSortMode.NAME -> byName
        GenreSortMode.TRACK_COUNT -> compareBy<Keyed<GenreWithCount>> { it.item.trackCount }.then(byName)
    }.let { sortedByKey({ it.genre }, it) }
    return if (sort.descending) ordered.asReversed() else ordered
}

/** An item with its folded sort key, which costs too much to compute again on every comparison. */
internal class Keyed<T>(val item: T, val key: String)

private inline fun <T> List<T>.sortedByKey(name: (T) -> String, comparator: Comparator<Keyed<T>>): List<T> =
    map { Keyed(it, name(it).toSortKey()) }.sortedWith(comparator).map { it.item }

/** How long a list keeps its upstream alive after the last collector, as everywhere above. */
private const val SUBSCRIPTION_TIMEOUT_MS = 5000L

/** [picked] in this order's row order, then those the order no longer shows (a filter, a hide). */
internal fun TrackOrder.pickedFirst(picked: Set<Long>): List<Long> {
    val shown = ids.filter { it in picked }
    return if (shown.size == picked.size) shown else shown + (picked - shown.toSet())
}
