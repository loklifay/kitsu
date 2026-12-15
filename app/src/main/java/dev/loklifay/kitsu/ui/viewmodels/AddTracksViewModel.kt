package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.LibrarySort
import dev.loklifay.kitsu.domain.model.SortDirection
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.TrackSortMode
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.paging.paged
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AddSource { TRACKS, FAVORITES, RECENT, ALBUMS, ARTISTS, FOLDERS, GENRES }

enum class GroupType { ALBUM, ARTIST, FOLDER, GENRE }

data class GroupRef(val type: GroupType, val id: Long = 0, val key: String = "", val title: String = "")

data class TrackGroup(
    val ref: GroupRef,
    val title: String,
    val subtitle: String,
    val artworkUri: String? = null,
    val trackCount: Int = 0,
)

sealed interface AddTracksContent {
    /** A list of tracks as an order; its rows come through [AddTracksViewModel.pages]. */
    data class Tracks(val order: TrackOrder) : AddTracksContent
    data class Groups(val groups: List<TrackGroup>) : AddTracksContent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AddTracksViewModel @Inject constructor(
    private val trackRepository: TrackRepository,
    private val trackOrders: TrackOrderRepository,
    private val albumRepository: AlbumRepository,
    private val artistRepository: ArtistRepository,
    private val folderRepository: FolderRepository,
    private val playlistRepository: PlaylistRepository,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val playlistId = MutableStateFlow(0L)

    private val _source = MutableStateFlow(AddSource.TRACKS)
    val source: StateFlow<AddSource> = _source.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _openGroup = MutableStateFlow<GroupRef?>(null)
    val openGroup: StateFlow<GroupRef?> = _openGroup.asStateFlow()

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    val existingTrackIds: StateFlow<Set<Long>> =
        playlistId.flatMapLatest { id ->
            if (id > 0) playlistRepository.observeTrackIdsInPlaylist(id) else flowOf(emptySet())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    /**
     * The open list; tracks are narrowed in SQL since they may be the whole library.
     * Groups are a few thousand at most and are narrowed in Kotlin.
     */
    val content: StateFlow<AddTracksContent?> =
        combine(_source, _openGroup, _query.settledQuery(), ::Triple)
            .flatMapLatest { (source, group, query) ->
                when {
                    group != null -> groupOrder(group, query).map(AddTracksContent::Tracks)

                    source == AddSource.TRACKS ->
                        trackOrders.observeLibrary(BY_TITLE, query).map(AddTracksContent::Tracks)

                    source == AddSource.FAVORITES -> trackOrders.observeFavorites(query).map(AddTracksContent::Tracks)

                    source == AddSource.RECENT ->
                        trackOrders.observeRecentlyAdded(0L, query).map(AddTracksContent::Tracks)

                    else -> groupsFor(source).map { groups ->
                        AddTracksContent.Groups(groups.narrowedBy(query) { g, q -> g.matches(q) })
                    }
                }
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val pages: Flow<PagingData<TrackEntry>> = content
        .mapNotNull { (it as? AddTracksContent.Tracks)?.order }
        .paged(trackOrders::rows)

    fun init(playlistId: Long) {
        this.playlistId.value = playlistId
    }

    fun setSource(source: AddSource) {
        _source.value = source
        _openGroup.value = null
    }

    fun setQuery(query: String) {
        _query.value = query
    }

    fun openGroup(ref: GroupRef?) {
        _openGroup.value = ref
        if (ref != null) _query.value = ""
    }

    fun toggle(trackId: Long) {
        _selected.value = _selected.value.toMutableSet().apply {
            if (!add(trackId)) remove(trackId)
        }
    }

    fun selectAll(trackIds: List<Long>) {
        _selected.value = LinkedHashSet(_selected.value).apply { addAll(trackIds) }
    }

    fun deselectAll(trackIds: List<Long>) {
        _selected.value = _selected.value - trackIds.toSet()
    }

    fun clearSelection() {
        _selected.value = emptySet()
    }

    fun selectGroup(ref: GroupRef) {
        viewModelScope.launch {
            selectAll(groupOrder(ref, query = "").first().ids.asList())
        }
    }

    private val submission = SingleSubmission()
    val adding: StateFlow<Boolean> = submission.busy

    /**
     * Runs on the application scope. Tracks picked during the write stay selected.
     * [onDone] gets the number added and an undo of exactly those entries, null when there are none.
     */
    fun addSelected(playlistId: Long, onDone: (count: Int, undo: (() -> Unit)?) -> Unit) {
        val ids = _selected.value.toList()
        if (ids.isEmpty()) return
        submission.launchIn(viewModelScope) {
            var added: List<Long>? = null
            val undo = startUndoable(
                applicationScope,
                change = {
                    playlistRepository.addTracksToPlaylist(playlistId, ids).also {
                        added = it
                    }.takeIf { it.isNotEmpty() }
                },
                restore = { entryIds -> playlistRepository.removeEntries(playlistId, entryIds) },
            ).await()
            val count = added?.size ?: return@launchIn
            deselectAll(ids)
            onDone(count, undo)
        }
    }

    private fun groupOrder(ref: GroupRef, query: String): Flow<TrackOrder> = when (ref.type) {
        GroupType.ALBUM -> trackOrders.observeAlbum(ref.id, query)
        GroupType.ARTIST -> trackOrders.observeArtist(ref.id, query)
        GroupType.FOLDER -> trackOrders.observeFolder(ref.id, query)
        GroupType.GENRE -> trackOrders.observeGenre(ref.key, query)
    }

    private fun groupsFor(source: AddSource): Flow<List<TrackGroup>> = when (source) {
        AddSource.ALBUMS -> albumRepository.getAllSortedByName().map { albums ->
            albums.map { album ->
                TrackGroup(
                    ref = GroupRef(GroupType.ALBUM, id = album.id, title = album.name),
                    title = album.name,
                    subtitle = album.artist.orEmpty(),
                    artworkUri = album.artworkUri,
                    trackCount = album.trackCount,
                )
            }
        }

        AddSource.ARTISTS -> artistRepository.getAllSortedByName().map { artists ->
            artists.map { artist ->
                TrackGroup(
                    ref = GroupRef(GroupType.ARTIST, id = artist.id, title = artist.name),
                    title = artist.name,
                    subtitle = "",
                    artworkUri = artist.artworkUri,
                    trackCount = artist.trackCount,
                )
            }
        }

        AddSource.FOLDERS -> folderRepository.getVisibleSortedByName().map { folders ->
            folders.map { folder ->
                TrackGroup(
                    ref = GroupRef(GroupType.FOLDER, id = folder.id, title = folder.name),
                    title = folder.name,
                    subtitle = folder.path,
                    trackCount = folder.trackCount,
                )
            }
        }

        AddSource.GENRES -> trackRepository.getGenresWithCount().map { genres ->
            genres.map { genre ->
                TrackGroup(
                    ref = GroupRef(GroupType.GENRE, key = genre.genre, title = genre.genre),
                    title = genre.genre,
                    subtitle = "",
                    trackCount = genre.trackCount,
                )
            }
        }

        else -> flowOf(emptyList())
    }

    /** The same fields the library tabs match: an album by name or artist, anything else by name. */
    private fun TrackGroup.matches(query: String): Boolean = title.contains(query, ignoreCase = true) ||
        (ref.type == GroupType.ALBUM && subtitle.contains(query, ignoreCase = true))
}

private val BY_TITLE = LibrarySort(TrackSortMode.TITLE, SortDirection.ASCENDING)
