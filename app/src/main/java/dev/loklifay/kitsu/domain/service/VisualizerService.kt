package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.service.PlaybackManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The spectrum of what is audible now, read from [SpectrumFrames] at the controller's position (the sinks run ahead).
 * Reference counted so the sinks analyse only while a visualiser is on screen; paused, cast or silent reads zero.
 */
@Singleton
class VisualizerService @Inject constructor(
    private val frames: SpectrumFrames,
    private val playbackManager: PlaybackManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var subscribers = 0
    private var ticker: Job? = null

    private val bands = FloatArray(BAND_COUNT)
    private val waveform = FloatArray(WAVEFORM_SIZE)

    private val _fftData = MutableStateFlow(FloatArray(BAND_COUNT))
    val fftData: StateFlow<FloatArray> = _fftData.asStateFlow()

    private val _waveformData = MutableStateFlow(FloatArray(WAVEFORM_SIZE))
    val waveformData: StateFlow<FloatArray> = _waveformData.asStateFlow()

    /** The kick and the bass line, 0..1; what the haze follows. */
    private val _bassLevel = MutableStateFlow(0f)
    val bassLevel: StateFlow<Float> = _bassLevel.asStateFlow()

    /** Main thread, like every caller: the visualisers acquire it from composition. */
    fun acquire() {
        subscribers++
        if (subscribers == 1) start()
    }

    fun release() {
        subscribers = (subscribers - 1).coerceAtLeast(0)
        if (subscribers == 0) stop()
    }

    private fun start() {
        frames.active = true
        ticker = scope.launch {
            while (isActive) {
                publish()
                delay(FRAME_INTERVAL_MS)
            }
        }
    }

    private fun stop() {
        ticker?.cancel()
        ticker = null
        frames.active = false
        frames.clear()
        publishSilence()
    }

    private fun publish() {
        val now = playbackManager.livePosition()?.takeIf { it.isPlaying }
        val bass = now?.let { frames.read(it.mediaId, it.positionMs * MICROS_PER_MILLI, bands, waveform) }
        if (bass == null) {
            if (_bassLevel.value != 0f || _fftData.value.any { it != 0f }) publishSilence()
            return
        }
        // New arrays each frame: a StateFlow holding the same array would never emit again.
        _fftData.value = bands.copyOf()
        _waveformData.value = waveform.copyOf()
        _bassLevel.value = bass
    }

    private fun publishSilence() {
        _fftData.value = FloatArray(BAND_COUNT)
        _waveformData.value = FloatArray(WAVEFORM_SIZE)
        _bassLevel.value = 0f
    }

    companion object {
        const val BAND_COUNT = SpectrumFrames.BAND_COUNT
        const val WAVEFORM_SIZE = SpectrumFrames.WAVEFORM_SIZE

        /** How often the levels move, and what the visualisers' fall-off is measured against. */
        const val FRAME_INTERVAL_MS = 33L

        private const val MICROS_PER_MILLI = 1000L
    }
}
