package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.AlbumPlayStats
import dev.loklifay.kitsu.domain.service.ArtistPlayStats
import dev.loklifay.kitsu.domain.service.ListeningTimeline
import dev.loklifay.kitsu.domain.service.PeriodSummary
import dev.loklifay.kitsu.domain.service.StatisticsService
import dev.loklifay.kitsu.domain.service.StatsMetric
import dev.loklifay.kitsu.domain.service.StatsPeriod
import dev.loklifay.kitsu.domain.service.TrackPlayStats
import dev.loklifay.kitsu.util.userFile
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Which of the three tops lists everything it has instead of its first rows. */
enum class StatsTop { TRACKS, ARTISTS, ALBUMS }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val statisticsService: StatisticsService,
    private val trackRepository: TrackRepository,
) : ViewModel() {

    private val _selectedPeriod = MutableStateFlow(StatsPeriod.WEEK)
    val selectedPeriod: StateFlow<StatsPeriod> = _selectedPeriod.asStateFlow()

    /** What all three tops are ranked by and what their rows show. */
    private val _metric = MutableStateFlow(StatsMetric.LISTENING_TIME)
    val metric: StateFlow<StatsMetric> = _metric.asStateFlow()

    private val _expanded = MutableStateFlow<Set<StatsTop>>(emptySet())
    val expanded: StateFlow<Set<StatsTop>> = _expanded.asStateFlow()

    val summary: StateFlow<PeriodSummary?> = _selectedPeriod
        .flatMapLatest { statisticsService.getSummary(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val timeline: StateFlow<ListeningTimeline?> = _selectedPeriod
        .flatMapLatest { statisticsService.getTimeline(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val topTracks: StateFlow<List<TrackPlayStats>> = top(StatsTop.TRACKS) { period, limit, metric ->
        statisticsService.getTopTracks(period, metric, limit)
    }

    val topArtists: StateFlow<List<ArtistPlayStats>> = top(StatsTop.ARTISTS) { period, limit, metric ->
        statisticsService.getTopArtists(period, metric, limit)
    }

    val topAlbums: StateFlow<List<AlbumPlayStats>> = top(StatsTop.ALBUMS) { period, limit, metric ->
        statisticsService.getTopAlbums(period, metric, limit)
    }

    val totalTrackCount: StateFlow<Int> = statisticsService.getTotalTrackCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private fun <T> top(which: StatsTop, load: (StatsPeriod, Int, StatsMetric) -> Flow<List<T>>): StateFlow<List<T>> =
        combine(_selectedPeriod, _metric, _expanded) { period, metric, expanded ->
            Triple(period, metric, if (which in expanded) EXPANDED_LIMIT else TOP_LIMIT)
        }
            // Expanding one top must not re-run the others' queries.
            .distinctUntilChanged()
            .flatMapLatest { (period, metric, limit) -> load(period, limit, metric) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun selectPeriod(period: StatsPeriod) {
        _selectedPeriod.value = period
    }

    fun selectMetric(metric: StatsMetric) {
        _metric.value = metric
    }

    fun toggleExpanded(which: StatsTop) {
        _expanded.value = _expanded.value.let { if (which in it) it - which else it + which }
    }

    suspend fun albumTracks(albumId: Long): List<Track> = trackRepository.getTracksByAlbumId(albumId).first()

    suspend fun artistTracks(artistId: Long): List<Track> = trackRepository.getTracksByArtistId(artistId).first()

    fun exportJson(uri: Uri, onSuccess: () -> Unit, onError: () -> Unit) =
        export("JSON", onSuccess, onError) { statisticsService.exportJson(_selectedPeriod.value, _metric.value, uri) }

    fun exportCsv(uri: Uri, onSuccess: () -> Unit, onError: () -> Unit) =
        export("CSV", onSuccess, onError) { statisticsService.exportCsv(_selectedPeriod.value, _metric.value, uri) }

    private fun export(format: String, onSuccess: () -> Unit, onError: () -> Unit, write: suspend () -> Unit) {
        viewModelScope.launch {
            if (userFile(TAG, "Statistics $format export", block = write) != null) onSuccess() else onError()
        }
    }
}

private const val TAG = "Statistics"
private const val TOP_LIMIT = 10
private const val EXPANDED_LIMIT = 50
private const val STOP_TIMEOUT_MS = 5000L
