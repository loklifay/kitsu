package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.service.ActiveEngines
import dev.loklifay.kitsu.domain.service.ActiveOutputPolicy
import dev.loklifay.kitsu.domain.service.AudioDspConfig
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.DspMeter
import dev.loklifay.kitsu.domain.service.SignalPath
import dev.loklifay.kitsu.domain.service.SignalPathState
import dev.loklifay.kitsu.service.PlaybackManager
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the main player's processing reported last; [recentLimiting] lights the clip indicator. */
data class DspReading(
    val filtering: Boolean = false,
    val dithering: Boolean = false,
    val noiseShaping: Boolean = false,
    val replayGainDb: Float = 0f,
    val limiterEngagements: Int = 0,
    val limiterBetweenSamples: Int = 0,
    val limiterDeepestDb: Float = 0f,
    val limiterLatencyMs: Float = 0f,
    val recentLimiting: Boolean = false,
    val config: AudioDspConfig = AudioDspConfig.NEUTRAL,
)

data class SignalPathUi(
    val path: SignalPath = SignalPath(),
    /** From the library row: MediaStore knows a FLAC's depth, the renderer's format does not carry it. */
    val sourceBits: Int? = null,
    val policy: OutputPolicy = OutputPolicy(),
    val address: String = AudioEffectsService.SPEAKER_ADDRESS,
    val profile: DeviceProfileEntity? = null,
    val engines: ActiveEngines = ActiveEngines(),
    val dsp: DspReading = DspReading(),
)

/** One thing the processing does to the sound, in the order the chain applies it. */
sealed interface ProcessingStage {
    data object PlatformEqualizer : ProcessingStage
    data class ParametricEq(val bands: Int) : ProcessingStage
    data class BassBoost(val ownDsp: Boolean) : ProcessingStage
    data class Virtualizer(val ownDsp: Boolean) : ProcessingStage
    data object Dynamics : ProcessingStage
    data object Mono : ProcessingStage
    data class Crossfeed(val preset: CrossfeedPreset) : ProcessingStage
    data class Balance(val value: Int) : ProcessingStage
    data class OutputLevel(val percent: Int) : ProcessingStage
    data class ReplayGain(val db: Float) : ProcessingStage
}

/** The live signal path for the sheet: the audio chain as the player built it, and what it does now. */
@HiltViewModel
class SignalPathViewModel @Inject constructor(
    signalPathState: SignalPathState,
    outputPolicy: ActiveOutputPolicy,
    audioEffectsService: AudioEffectsService,
    private val dspSettings: AudioDspSettings,
    private val meter: DspMeter,
    playbackManager: PlaybackManager,
    private val trackDao: TrackDao,
) : ViewModel() {

    private val sourceBits: Flow<Int?> = playbackManager.uiState
        .map { it.currentTrack?.id?.takeIf { id -> id > 0 } }
        .distinctUntilChanged()
        .map { id -> id?.let { trackDao.getTrackById(it)?.bitsPerSample } }

    /** The meter is written per audio buffer; polling a few times a second is enough to read it. */
    private val readings: Flow<DspReading> = flow {
        var lastMediaId: String? = null
        var lastCount = 0
        var litPolls = 0
        while (true) {
            val count = meter.limiterEngagements
            val mediaId = meter.mediaId
            litPolls = if (mediaId == lastMediaId && count > lastCount) LIT_POLLS else (litPolls - 1).coerceAtLeast(0)
            lastMediaId = mediaId
            lastCount = count
            emit(
                DspReading(
                    filtering = meter.filtering,
                    dithering = meter.dithering,
                    noiseShaping = meter.noiseShaping,
                    replayGainDb = meter.replayGainDb,
                    limiterEngagements = count,
                    limiterBetweenSamples = meter.limiterBetweenSamples,
                    limiterDeepestDb = meter.limiterDeepestDb,
                    limiterLatencyMs = meter.limiterLatencyMs,
                    recentLimiting = litPolls > 0,
                    config = dspSettings.config,
                ),
            )
            delay(POLL_MS)
        }
    }.distinctUntilChanged()

    private val output = combine(
        outputPolicy.policy,
        audioEffectsService.activeAddress,
        audioEffectsService.activeProfile,
        audioEffectsService.engines,
    ) { policy, address, profile, engines ->
        SignalPathUi(policy = policy, address = address, profile = profile, engines = engines)
    }

    val state: StateFlow<SignalPathUi> = combine(
        signalPathState.path,
        sourceBits,
        output,
        readings,
    ) { path, bits, ui, dsp -> ui.copy(path = path, sourceBits = bits, dsp = dsp) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_MS), SignalPathUi())

    private companion object {
        const val POLL_MS = 250L

        /** How long the clip indicator stays lit after the limiter caught a peak: one second. */
        const val LIT_POLLS = 4
        const val SUBSCRIPTION_MS = 5_000L
    }
}

/**
 * What the chain does, platform engines first as they sit on the session after the sink.
 * An engine the device lacks is replaced by the app's own filters, which the config then carries.
 */
fun processingStages(ui: SignalPathUi): List<ProcessingStage> {
    if (!ui.policy.mode.processes) return emptyList()
    val config = ui.dsp.config
    return buildList {
        val bands = config.bands.count { it.gainMb != 0 }
        if (bands > 0) add(ProcessingStage.ParametricEq(bands))
        if (ui.engines.equalizer) add(ProcessingStage.PlatformEqualizer)
        if (config.bassBoost > 0 || ui.engines.bassBoost) add(ProcessingStage.BassBoost(ownDsp = config.bassBoost > 0))
        if (config.virtualizer > 0 || ui.engines.virtualizer) {
            add(ProcessingStage.Virtualizer(ownDsp = config.virtualizer > 0))
        }
        if (config.mono) add(ProcessingStage.Mono)
        if (config.crossfeed != CrossfeedPreset.OFF) add(ProcessingStage.Crossfeed(config.crossfeed))
        if (config.balance != 0) add(ProcessingStage.Balance(config.balance))
        if (config.gainPercent < AudioDspConfig.MAX_GAIN_PERCENT) add(ProcessingStage.OutputLevel(config.gainPercent))
        if (ui.dsp.replayGainDb != 0f) add(ProcessingStage.ReplayGain(ui.dsp.replayGainDb))
        if (ui.engines.dynamics) add(ProcessingStage.Dynamics)
    }
}
