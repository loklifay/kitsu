package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PlaylistPreferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.SystemPlaylistCounts
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.inIdOrder
import dev.loklifay.kitsu.domain.model.knownStats
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.DeletionKind
import dev.loklifay.kitsu.domain.service.PendingDeletion
import dev.loklifay.kitsu.domain.service.PendingDeletions
import dev.loklifay.kitsu.domain.service.PlaylistCoverService
import dev.loklifay.kitsu.domain.service.PlaylistExportService
import dev.loklifay.kitsu.domain.service.PlaylistFormat
import dev.loklifay.kitsu.domain.service.PlaylistShortcutService
import dev.loklifay.kitsu.domain.service.StatisticsService
import dev.loklifay.kitsu.domain.service.StatsMetric
import dev.loklifay.kitsu.domain.service.StatsPeriod
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.paging.paged
import dev.loklifay.kitsu.util.userFile
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class PlaylistSortMode(val key: String) {
    CUSTOM("custom"),
    NAME("name"),
    RECENT("recent"),
    CREATED("created"),
    TRACK_COUNT("track_count"),
    ;

    companion object {
        fun fromKey(key: String): PlaylistSortMode = entries.firstOrNull { it.key == key } ?: CUSTOM
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("TooManyFunctions") // single hub for every playlist action the UI can trigger
@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val trackRepository: TrackRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val exportService: PlaylistExportService,
    private val coverService: PlaylistCoverService,
    private val shortcutService: PlaylistShortcutService,
    private val pendingDeletions: PendingDeletions,
    private val statisticsService: StatisticsService,
    private val trackOrders: TrackOrderRepository,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    val playlistPreferences: StateFlow<PlaylistPreferences> =
        preferencesRepository.playlistPreferences
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlaylistPreferences())

    val sortMode: StateFlow<PlaylistSortMode> =
        playlistPreferences.map { PlaylistSortMode.fromKey(it.sortMode) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlaylistSortMode.CUSTOM)

    val gridView: StateFlow<Boolean> =
        playlistPreferences.map { it.gridView }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    /** Regular playlists only: the valid targets for "add to playlist". */
    val userPlaylists: StateFlow<List<Playlist>> =
        playlistRepository.getUserPlaylists()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Everything the user made, smart ones included, ordered and filtered for the list screen. */
    val playlists: StateFlow<List<Playlist>> =
        combine(
            playlistRepository.getAllPlaylists(),
            _searchQuery.settledQuery(),
            sortMode,
        ) { all, query, mode ->
            sortPlaylists(all.narrowedBy(query, Playlist::matchesFilter), mode)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** playlistId → up to four artwork URIs, used for the automatic mosaic cover. */
    val playlistArtwork: StateFlow<Map<Long, List<String>>> =
        playlistRepository.observePlaylistArtwork()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** The period the "top of the period" playlist ranks; an unknown stored name reads as a month. */
    val topPeriod: StateFlow<StatsPeriod> =
        playlistPreferences.map { prefs ->
            StatsPeriod.entries.firstOrNull { it.name == prefs.topPeriod } ?: StatsPeriod.MONTH
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatsPeriod.MONTH)

    private val systemContents = mutableMapOf<String, StateFlow<SystemPlaylistContent?>>()

    /**
     * Only the playlist the screen shows, so the others are not loaded.
     * Null until the first answer, so a loading playlist does not show as empty.
     */
    fun systemPlaylist(type: String): StateFlow<SystemPlaylistContent?> = systemContents.getOrPut(type) {
        systemPlaylistFlow(type).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)
    }

    private val systemPages = mutableMapOf<String, Flow<PagingData<TrackEntry>>>()

    /** The rows of a system playlist that comes as an order: favourites and recently added. */
    fun systemPlaylistPages(type: String): Flow<PagingData<TrackEntry>> = systemPages.getOrPut(type) {
        systemPlaylist(type).mapNotNull { it?.order }.paged(trackOrders::rows)
    }

    private fun systemPlaylistFlow(type: String): Flow<SystemPlaylistContent> = when (type) {
        "favorites" -> trackOrders.observeFavorites().map { SystemPlaylistContent(emptyList(), order = it) }

        "recently_played" -> playlistPreferences.flatMapLatest { prefs ->
            val limit = prefs.recentlyPlayedLimit
            if (limit <= 0) flowOf(emptyList<Track>()) else trackRepository.getRecentlyPlayed(limit)
        }.map { SystemPlaylistContent(it) }

        "most_played" -> playlistPreferences.flatMapLatest { prefs ->
            val limit = prefs.mostPlayedLimit
            if (limit <= 0) flowOf(emptyList<Track>()) else trackRepository.getMostPlayed(limit)
        }.map { tracks -> SystemPlaylistContent(tracks, tracks.associate { it.id to it.knownStats.playCount }) }

        "recently_added" -> playlistPreferences.flatMapLatest { prefs ->
            val since = prefs.recentlyAddedSince()
            if (since == null) flowOf(TrackOrder.EMPTY) else trackOrders.observeRecentlyAdded(since)
        }.map { SystemPlaylistContent(emptyList(), order = it) }

        TOP_OF_PERIOD -> topPeriod.flatMapLatest { period ->
            statisticsService.getTopTracks(period, StatsMetric.LISTENING_TIME, TOP_OF_PERIOD_LIMIT)
        }.map { stats ->
            SystemPlaylistContent(stats.map { it.track }, stats.associate { it.track.id to it.playCount })
        }

        else -> flowOf(SystemPlaylistContent(emptyList()))
    }

    /** Counted in SQL, so the playlist list does not map whole lists for the numbers. */
    val systemPlaylistCounts: StateFlow<SystemPlaylistCounts> =
        playlistPreferences.flatMapLatest { prefs ->
            val since = prefs.recentlyAddedSince()
            trackRepository.observeSystemPlaylistCounts(since).map { counts ->
                counts.copy(
                    recentlyPlayed = counts.recentlyPlayed.coerceAtMost(prefs.recentlyPlayedLimit.coerceAtLeast(0)),
                    mostPlayed = counts.mostPlayed.coerceAtMost(prefs.mostPlayedLimit.coerceAtLeast(0)),
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SystemPlaylistCounts())

    val topOfPeriodCount: StateFlow<Int> =
        topPeriod.flatMapLatest { statisticsService.getTopTracks(it, StatsMetric.LISTENING_TIME, TOP_OF_PERIOD_LIMIT) }
            .map { it.size }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val selectedPlaylistId = MutableStateFlow<Long?>(null)

    val currentPlaylist: StateFlow<Playlist?> =
        selectedPlaylistId.flatMapLatest { id ->
            if (id != null) {
                playlistRepository.getById(id)
            } else {
                flowOf(null)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val smartOrders = mutableMapOf<Long, StateFlow<TrackOrder?>>()
    private val smartPages = mutableMapOf<Long, Flow<PagingData<TrackEntry>>>()

    /**
     * A smart playlist as its stored result, which shows at once and follows each refresh; null until
     * read. Its rows come a page at a time from [smartPlaylistPages].
     */
    fun smartPlaylistOrder(playlistId: Long): StateFlow<TrackOrder?> = smartOrders.getOrPut(playlistId) {
        trackOrders.observePlaylist(playlistId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)
    }

    fun smartPlaylistPages(playlistId: Long): Flow<PagingData<TrackEntry>> = smartPages.getOrPut(playlistId) {
        smartPlaylistOrder(playlistId).filterNotNull().paged(trackOrders::rows)
    }

    // Buffered and dropping: many callers of addTracksToPlaylist have no toast collector,
    // and an unbuffered emit would suspend them until the ViewModel dies.
    private val _events = MutableSharedFlow<PlaylistEvent>(
        extraBufferCapacity = EVENT_BUFFER,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events = _events.asSharedFlow()

    /** One playlist as stored, null once it is deleted. */
    fun playlist(playlistId: Long): Flow<Playlist?> = playlistRepository.getById(playlistId)

    fun loadPlaylist(playlistId: Long) {
        selectedPlaylistId.value = playlistId
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortMode(mode: PlaylistSortMode) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(PreferenceKeys.PLAYLIST_SORT_MODE, mode.key)
        }
    }

    fun setGridView(grid: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(PreferenceKeys.PLAYLIST_GRID_VIEW, grid)
        }
    }

    fun createPlaylist(name: String, description: String? = null, coverSource: Uri? = null, icon: String = "") {
        viewModelScope.launch {
            val id = playlistRepository.createWithEntries(name, emptyList(), description, icon)
            coverSource?.let { coverService.setCoverFromUri(it, id) }
            _events.emit(PlaylistEvent.PlaylistCreated(id, name))
        }
    }

    fun createPlaylistWithTrack(name: String, trackId: Long) {
        viewModelScope.launch {
            val id = playlistRepository.createWithEntries(name, listOf(trackId))
            _events.emit(PlaylistEvent.PlaylistCreated(id, name))
        }
    }

    fun createPlaylistWithTracks(name: String, trackIds: List<Long>) {
        viewModelScope.launch {
            val id = playlistRepository.createWithEntries(name, trackIds)
            _events.emit(PlaylistEvent.PlaylistCreated(id, name))
        }
    }

    fun updatePlaylistInfo(playlistId: Long, name: String, description: String?, icon: String) {
        viewModelScope.launch {
            playlistRepository.updatePlaylistInfo(playlistId, name, description)
            playlistRepository.setIcon(playlistId, icon)
        }
    }

    /** Hides the playlist at once; [onDeleted] gets the token the undo toast settles. */
    fun deletePlaylist(playlistId: Long, onDeleted: (PendingDeletion) -> Unit) {
        viewModelScope.launch {
            pendingDeletions.delete(DeletionKind.PLAYLIST, playlistId)?.let(onDeleted)
        }
    }

    /** Blank [sortKey] is the playlist's own order. */
    fun setTrackOrder(playlistId: Long, sortKey: String) {
        viewModelScope.launch { playlistRepository.setSortMode(playlistId, sortKey) }
    }

    fun duplicatePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            val newId = playlistRepository.duplicatePlaylist(playlistId, newName)
            if (newId > 0) {
                _events.emit(PlaylistEvent.PlaylistCreated(newId, newName))
            }
        }
    }

    fun setPinned(playlistId: Long, pinned: Boolean) {
        viewModelScope.launch {
            playlistRepository.setPinned(playlistId, pinned)
            shortcutService.refreshDynamicShortcuts()
        }
    }

    fun addHomeScreenShortcut(playlistId: Long) {
        viewModelScope.launch {
            val accepted = shortcutService.pinToHomeScreen(playlistId)
            if (!accepted) _events.emit(PlaylistEvent.ShortcutUnsupported)
        }
    }

    fun savePlaylistOrder(orderedIds: List<Long>) {
        viewModelScope.launch { playlistRepository.savePlaylistOrder(orderedIds) }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            playlistRepository.addTrackToPlaylist(playlistId, trackId)
        }
    }

    fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>) {
        viewModelScope.launch {
            playlistRepository.addTracksToPlaylist(playlistId, trackIds)
        }
    }

    /**
     * Empties the playlist; [onCleared] gets an undo that restores the tracks in their order.
     * The undo runs on the application scope; its toast outlives this view model.
     */
    fun clearPlaylist(playlistId: Long, onCleared: (restore: () -> Unit) -> Unit) {
        viewModelScope.launch {
            val removed = playlistRepository.clearPlaylist(playlistId)
            onCleared { applicationScope.launch { playlistRepository.restoreEntries(playlistId, removed) } }
        }
    }

    /** Covers offered for the playlist; a smart playlist's come from its stored result. */
    suspend fun coverChoices(playlistId: Long): List<String> = playlistRepository.artworkOf(playlistId, COVER_CHOICES)

    /** For a menu that plays or queues the whole playlist: a smart playlist's rules are run for ids alone. */
    suspend fun idsOf(playlist: Playlist): LongArray = if (playlist.isSmart) {
        playlist.smartRules?.let { playlistRepository.evaluateSmartPlaylistIds(it) }.orEmpty().toLongArray()
    } else {
        playlistRepository.getVisibleTrackIds(playlist.id).toLongArray()
    }

    fun setCoverFromGallery(playlistId: Long, uri: Uri) {
        viewModelScope.launch {
            val result = coverService.setCoverFromUri(uri, playlistId)
            _events.emit(if (result != null) PlaylistEvent.CoverUpdated else PlaylistEvent.CoverFailed)
        }
    }

    fun setCoverFromTrackArt(playlistId: Long, artworkUri: String) {
        viewModelScope.launch {
            val result = coverService.setCoverFromTrackArt(artworkUri, playlistId)
            _events.emit(if (result != null) PlaylistEvent.CoverUpdated else PlaylistEvent.CoverFailed)
        }
    }

    fun generateMosaicCover(playlistId: Long) {
        viewModelScope.launch {
            val artworks = playlistRepository.artworkOf(playlistId, MOSAIC_TILES)
            val result = coverService.generateMosaic(artworks, playlistId)
            _events.emit(if (result != null) PlaylistEvent.CoverUpdated else PlaylistEvent.CoverFailed)
        }
    }

    fun resetCover(playlistId: Long) {
        viewModelScope.launch {
            coverService.resetCover(playlistId)
            _events.emit(PlaylistEvent.CoverUpdated)
        }
    }

    /** Re-evaluates and stores the result that the count, the screen and Android Auto read. */
    fun refreshSmartPlaylist(playlistId: Long) {
        viewModelScope.launch { playlistRepository.refreshSmartPlaylist(playlistId) }
    }

    /** [shownIds] is the list on screen; when null, the rules are run. */
    fun convertSmartToRegular(playlistId: Long, name: String, shownIds: LongArray? = null) {
        viewModelScope.launch {
            val newId = playlistRepository.convertSmartToRegular(playlistId, name, shownIds?.asList())
            if (newId > 0) {
                _events.emit(PlaylistEvent.Converted(newId, name))
            } else {
                _events.emit(PlaylistEvent.Error(R.string.playlist_convert_failed))
            }
        }
    }

    fun setRecentlyPlayedLimit(limit: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(PreferenceKeys.RECENTLY_PLAYED_LIMIT, limit)
        }
    }

    fun setMostPlayedLimit(limit: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(PreferenceKeys.MOST_PLAYED_LIMIT, limit)
        }
    }

    fun setRecentlyAddedPeriod(period: String) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(PreferenceKeys.RECENTLY_ADDED_PERIOD, period)
        }
    }

    fun setTopPeriod(period: StatsPeriod) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(PreferenceKeys.TOP_PLAYLIST_PERIOD, period.name)
        }
    }

    /** Exports [shownIds], the list on screen, or the current playlist when null, as after a process restart. */
    fun exportById(playlistId: Long, uri: Uri, format: PlaylistFormat, shownIds: LongArray? = null) {
        viewModelScope.launch {
            val playlist = playlistRepository.getById(playlistId).first()
            if (playlist == null) {
                _events.emit(PlaylistEvent.Error(R.string.playlist_export_missing))
                return@launch
            }
            val tracks = when {
                shownIds != null -> shownIds.asList().let { trackRepository.getByIds(it).inIdOrder(it) }
                playlist.isSmart -> playlist.smartRules?.let { playlistRepository.evaluateSmartPlaylist(it) }.orEmpty()
                else -> null
            }
            val written = userFile("PlaylistViewModel", "Playlist export") {
                if (tracks != null) {
                    exportService.exportTracks(tracks, uri, format)
                } else {
                    exportService.exportPlaylist(playlist.id, uri, format)
                }
            } != null
            _events.emit(
                if (written) PlaylistEvent.ExportSuccess else PlaylistEvent.Error(R.string.playlist_export_failed),
            )
        }
    }

    private fun sortPlaylists(playlists: List<Playlist>, mode: PlaylistSortMode): List<Playlist> {
        val comparator: Comparator<Playlist> = when (mode) {
            PlaylistSortMode.CUSTOM -> compareBy<Playlist> { it.sortOrder }.thenByDescending { it.updatedAt }
            PlaylistSortMode.NAME -> compareBy { it.name.toSortKey() }
            PlaylistSortMode.RECENT -> compareByDescending { it.updatedAt }
            PlaylistSortMode.CREATED -> compareByDescending { it.createdAt }
            PlaylistSortMode.TRACK_COUNT -> compareByDescending { it.trackCount }
        }
        return playlists.sortedWith(compareByDescending<Playlist> { it.isPinned }.then(comparator))
    }
}

/**
 * A system playlist's tracks and, where the list is ranked by them, each track's plays.
 * [order] replaces [tracks] for the playlists that may hold the whole library (favourites and
 * recently added), whose rows are paged in; the capped ones are held whole.
 */
data class SystemPlaylistContent(
    val tracks: List<Track>,
    val plays: Map<Long, Int>? = null,
    val order: TrackOrder? = null,
)

/** The key of the "top of the period" system playlist, as routes and playback sources carry it. */
const val TOP_OF_PERIOD = "top_period"

sealed interface PlaylistEvent {
    data class PlaylistCreated(val id: Long, val name: String) : PlaylistEvent

    /** A smart playlist was copied into a regular one, which the screen then opens. */
    data class Converted(val id: Long, val name: String) : PlaylistEvent
    data object CoverUpdated : PlaylistEvent
    data object ShortcutUnsupported : PlaylistEvent
    data object CoverFailed : PlaylistEvent
    data object ExportSuccess : PlaylistEvent
    data class Error(@StringRes val messageRes: Int) : PlaylistEvent
}

private const val EVENT_BUFFER = 8
private const val MOSAIC_TILES = 4
private const val COVER_CHOICES = 20
private const val TOP_OF_PERIOD_LIMIT = 100
private const val STOP_TIMEOUT_MS = 5000L
