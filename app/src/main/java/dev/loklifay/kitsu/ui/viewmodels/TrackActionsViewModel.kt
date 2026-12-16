package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackStatsDao
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.SelectionSummary
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.inIdOrder
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.repository.TrackVisibilityRepository
import dev.loklifay.kitsu.domain.service.HapticService
import dev.loklifay.kitsu.ui.screens.library.components.DEFAULT_TRACK_MENU_TILES
import dev.loklifay.kitsu.ui.screens.library.components.TrackMenuTile
import dev.loklifay.kitsu.ui.screens.library.components.parseTrackMenuTiles
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Separate from `LibraryViewModel` so the shared track row does not start every library list flow. */
@HiltViewModel
class TrackActionsViewModel @Inject constructor(
    private val trackRepository: TrackRepository,
    private val visibility: TrackVisibilityRepository,
    private val artistRepository: ArtistRepository,
    trackStatsDao: TrackStatsDao,
    private val hapticService: HapticService,
    preferences: UserPreferencesRepository,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    /** The tiles every track menu opens with. */
    val menuTiles: StateFlow<List<TrackMenuTile>> = preferences.appearancePreferences
        .map { it.trackMenuTiles }
        .distinctUntilChanged()
        .map(::parseTrackMenuTiles)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), DEFAULT_TRACK_MENU_TILES)

    /** Where each unfinished track was left, so a row can show how far it got. */
    val resumePoints: StateFlow<Map<Long, Long>> = trackStatsDao.observeResumePoints()
        .map { points -> points.associate { it.trackId to it.savedPositionMs } }
        // Room invalidates per table, so every play count written re-runs this query and re-emits an identical map.
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyMap())

    /** Null for a stream or an opened file. */
    fun observeRow(trackId: Long): Flow<Track?> = trackRepository.getById(trackId).distinctUntilChanged()

    suspend fun artistsOf(track: Track): List<Artist> = artistRepository.creditedOn(track.id, track.artist)

    suspend fun summarize(ids: List<Long>): SelectionSummary = trackRepository.summarize(ids)

    /**
     * Reads the rows of [ids] in that order for an action on their files (trimming, deleting, editing tags);
     * a selection holds ids alone. Runs in this scope, so the requesting bar may already be gone.
     * [onEmpty] runs instead when none of them is a row any more.
     */
    fun withTracks(ids: List<Long>, onEmpty: () -> Unit, block: (List<Track>) -> Unit) {
        viewModelScope.launch {
            val distinctIds = ids.distinct()
            val tracks = trackRepository.getByIds(distinctIds).inIdOrder(distinctIds)
            if (tracks.isEmpty()) onEmpty() else block(tracks)
        }
    }

    /** Goes through [HapticService] so the haptics setting applies. */
    fun longPressFeedback() = hapticService.longPress()

    /** A detent under a finger that cannot see what it picks, like a letter of the A–Z rail. */
    fun selectionFeedback() = hapticService.selection()

    fun toggleFavorite(track: Track) {
        viewModelScope.launch { trackRepository.setFavorite(track.id, !track.isFavorite) }
    }

    /**
     * [onChanged] gets the tracks this changed, which are all an undo should put back.
     * The write outlives this screen; [onChanged] does not.
     */
    fun setFavorites(trackIds: Collection<Long>, favorite: Boolean, onChanged: (List<Long>) -> Unit = {}) {
        applicationScope.launch {
            val changed = trackRepository.setFavorites(trackIds, favorite)
            viewModelScope.launch { onChanged(changed) }
        }
    }

    fun setHidden(trackIds: Collection<Long>, hidden: Boolean) {
        applicationScope.launch { visibility.setHidden(trackIds, hidden) }
    }

    fun hideTrack(trackId: Long) {
        applicationScope.launch { visibility.setHidden(trackId, true) }
    }

    fun unhideTrack(trackId: Long) {
        applicationScope.launch { visibility.setHidden(trackId, false) }
    }

    fun setHiddenFromLibrary(trackId: Long, hidden: Boolean) {
        applicationScope.launch { visibility.setHiddenFromLibrary(trackId, hidden) }
    }

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}
