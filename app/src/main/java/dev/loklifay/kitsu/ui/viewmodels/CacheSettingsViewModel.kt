package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.scanner.WaveformGenerationWorker
import dev.loklifay.kitsu.domain.service.ArtworkCacheService
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import dev.loklifay.kitsu.domain.service.WaveformCacheUsage
import dev.loklifay.kitsu.service.ExternalMediaResolver
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** On-disk caches: how much they hold, and the library-wide waveform pass that fills one of them. */
@HiltViewModel
class CacheSettingsViewModel @Inject constructor(
    waveformCacheService: WaveformCacheService,
    private val artworkCacheService: ArtworkCacheService,
    private val externalMediaResolver: ExternalMediaResolver,
    private val passProgress: LibraryPassProgress,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    val waveformCache: StateFlow<WaveformCacheUsage> = waveformCacheService.usage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), WaveformCacheUsage())

    private val _artworkCacheBytes = MutableStateFlow(0L)
    val artworkCacheBytes: StateFlow<Long> = _artworkCacheBytes.asStateFlow()

    /** Progress of the library-wide waveform cache generation (see [WaveformGenerationWorker]). */
    val waveformGenState: StateFlow<LibraryPassProgress.State> =
        passProgress.state(LibraryPassProgress.Kind.WAVEFORMS)

    fun refreshArtworkCacheSize() {
        viewModelScope.launch {
            _artworkCacheBytes.value =
                artworkCacheService.getStoredBytes() + externalMediaResolver.getCacheSizeBytes()
        }
    }

    fun toggleWaveformGeneration() {
        if (waveformGenState.value.running) {
            WaveformGenerationWorker.cancel(appContext)
        } else {
            WaveformGenerationWorker.enqueue(appContext)
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
