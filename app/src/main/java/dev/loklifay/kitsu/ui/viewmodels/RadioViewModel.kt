package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.repository.RadioRepository
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.domain.model.isPlayableStreamUrl
import dev.loklifay.kitsu.domain.service.DeletionKind
import dev.loklifay.kitsu.domain.service.PendingDeletion
import dev.loklifay.kitsu.domain.service.PendingDeletions
import dev.loklifay.kitsu.domain.service.RadioImportService
import dev.loklifay.kitsu.service.MediaItemMapper
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.util.WallClock
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Narrow so the home section and the radio screen start no library flows. */
@HiltViewModel
class RadioViewModel @Inject constructor(
    private val radioRepository: RadioRepository,
    private val radioImportService: RadioImportService,
    private val playbackManager: PlaybackManager,
    private val clock: WallClock,
    private val pendingDeletions: PendingDeletions,
) : ViewModel() {

    private val _importResults = MutableSharedFlow<RadioImportService.Result?>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** What an import file turned out to hold; null means it could not be read. */
    val importResults: SharedFlow<RadioImportService.Result?> = _importResults

    val stations: StateFlow<List<RadioStation>> = radioRepository.observeStations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** A stream's title changes to the song, so the station is read from the controller's media id. */
    val onAir: StateFlow<OnAir?> = playbackManager.playbackState
        .distinctUntilChangedBy { Triple(it.queueVersion, it.trackTransitions, it.playbackStatus) }
        .map { state ->
            MediaItemMapper.radioStationIdOf(playbackManager.livePosition()?.mediaId)
                ?.let { OnAir(stationId = it, playing = state.isPlaying) }
        }
        .flowOn(Dispatchers.Main.immediate)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun play(station: RadioStation) {
        playbackManager.queue.playRadioStation(station)
        viewModelScope.launch { radioRepository.markPlayed(station.id, clock.nowMs()) }
    }

    fun addStation(name: String, url: String) {
        viewModelScope.launch { radioRepository.addStation(name, url) }
    }

    fun updateStation(stationId: Long, name: String, url: String) {
        viewModelScope.launch { radioRepository.updateStation(stationId, name, url) }
    }

    /** Hides the station at once; [onPending] decides whether it is purged or brought back. */
    fun deleteStation(stationId: Long, onPending: (PendingDeletion) -> Unit) {
        viewModelScope.launch { pendingDeletions.delete(DeletionKind.RADIO_STATION, stationId)?.let(onPending) }
    }

    fun reorder(stationIds: List<Long>) {
        viewModelScope.launch { radioRepository.reorder(stationIds) }
    }

    fun importStations(uri: Uri) {
        viewModelScope.launch { _importResults.emit(radioImportService.import(uri)) }
    }

    /** Checked by the dialog before the address is stored, so a typo never reaches the player. */
    fun isValidUrl(url: String): Boolean = isPlayableStreamUrl(url)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** The station the player holds; [playing] is false while it is paused or buffering. */
data class OnAir(val stationId: Long, val playing: Boolean)
