package dev.loklifay.kitsu.ui.viewmodels

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.DynamicColorService
import dev.loklifay.kitsu.ui.navigation.AlbumDetailRoute
import dev.loklifay.kitsu.util.CalendarDays
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AlbumDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    albumRepository: AlbumRepository,
    trackRepository: TrackRepository,
    private val playbackHistoryDao: PlaybackHistoryDao,
    calendarDays: CalendarDays,
    artistRepository: ArtistRepository,
    dynamicColorService: DynamicColorService,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<AlbumDetailRoute>()
    private val albumId = route.albumId

    val album: StateFlow<Loaded<Album>> = albumRepository.getById(albumId).asLoaded()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Loaded.Loading)

    /** The cover's own colour for the header's wash; null without a cover or a readable palette. */
    val artworkTint: StateFlow<Color?> = album
        .map { it.valueOrNull?.artworkUri }
        .distinctUntilChanged()
        .mapLatest { uri -> dynamicColorService.extractColors(uri).takeUnless { it.isDefault }?.primary }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** The artist row the album credits, so the header's artist line can open it. */
    val artistId: StateFlow<Long?> = album
        .map { loaded -> loaded.valueOrNull?.let { it.albumArtist?.takeIf(String::isNotBlank) ?: it.artist } }
        .distinctUntilChanged()
        .mapLatest { name -> name?.let { artistRepository.getByName(it)?.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val tracks: StateFlow<List<Track>> = trackRepository.getTracksByAlbumId(albumId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dailyStats: StateFlow<DailyStats> =
        weeklyListeningStats(calendarDays) { from, to -> playbackHistoryDao.observeAlbumPlays(albumId, from, to) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DailyStats())
}
