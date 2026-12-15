package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.ArtistDao
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.service.RemoteArtworkService
import dev.loklifay.kitsu.ui.navigation.ArtistDetailRoute
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.paging.paged
import dev.loklifay.kitsu.util.CalendarDays
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ArtistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    artistRepository: ArtistRepository,
    private val trackOrders: TrackOrderRepository,
    albumRepository: AlbumRepository,
    private val playbackHistoryDao: PlaybackHistoryDao,
    calendarDays: CalendarDays,
    private val artistDao: ArtistDao,
    private val remoteArtworkService: RemoteArtworkService,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<ArtistDetailRoute>()
    private val artistId = route.artistId

    val artist: StateFlow<Loaded<Artist>> = artistRepository.getById(artistId).asLoaded()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Loaded.Loading)

    private val presentArtist = artist.mapNotNull { it.valueOrNull }

    /** Every track that credits the artist; null until read. */
    val order: StateFlow<TrackOrder?> = presentArtist
        .flatMapLatest { trackOrders.observeArtist(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val pages: Flow<PagingData<TrackEntry>> = order.filterNotNull().paged(trackOrders::rows)

    val albums: StateFlow<List<Album>> = presentArtist
        .flatMapLatest { albumRepository.getByArtistId(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _photoLookup = MutableStateFlow<PhotoLookup?>(null)

    /** Where a "find a photo" request stands; null when none was made. */
    val photoLookup: StateFlow<PhotoLookup?> = _photoLookup.asStateFlow()

    /** One artist's photo on request, from the sources the library's image fetching may use. */
    fun findPhoto() {
        val name = artist.value.valueOrNull?.name?.takeIf(String::isNotBlank) ?: return
        if (_photoLookup.value == PhotoLookup.SEARCHING) return
        _photoLookup.value = PhotoLookup.SEARCHING
        viewModelScope.launch {
            val sources = preferences.scannerPreferences.first().albumArtSources
            _photoLookup.value = if (!remoteArtworkService.canFetchArtistImages(sources)) {
                PhotoLookup.NO_SOURCE
            } else {
                val uri = remoteArtworkService.fetchArtistImage(name, sources)
                if (uri != null) artistDao.updateArtwork(artistId, uri)
                if (uri != null) PhotoLookup.FOUND else PhotoLookup.NOT_FOUND
            }
        }
    }

    fun clearPhotoLookup() {
        if (_photoLookup.value != PhotoLookup.SEARCHING) _photoLookup.value = null
    }

    val dailyStats: StateFlow<DailyStats> =
        weeklyListeningStats(calendarDays) { from, to -> playbackHistoryDao.observeArtistPlays(artistId, from, to) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DailyStats())
}

/** Artist photos come only from Deezer. */
enum class PhotoLookup { SEARCHING, FOUND, NOT_FOUND, NO_SOURCE }
