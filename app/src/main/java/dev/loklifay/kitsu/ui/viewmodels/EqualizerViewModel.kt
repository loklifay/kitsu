package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.dao.EqPresetDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import dev.loklifay.kitsu.domain.model.EqCurve
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.clamped
import dev.loklifay.kitsu.domain.model.decodeBandLevels
import dev.loklifay.kitsu.domain.model.decodeParametricBands
import dev.loklifay.kitsu.domain.model.encodeBandLevels
import dev.loklifay.kitsu.domain.model.encodeParametricBands
import dev.loklifay.kitsu.domain.service.AudioDspConfig
import dev.loklifay.kitsu.domain.service.AudioEffectAvailability
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.DeviceProfileSeed
import dev.loklifay.kitsu.domain.service.DynamicsProcessingManager
import dev.loklifay.kitsu.domain.service.EqCurveFileService
import dev.loklifay.kitsu.domain.service.EqualizerManager
import dev.loklifay.kitsu.domain.service.ImportedCurve
import dev.loklifay.kitsu.domain.service.OutputTemplate
import dev.loklifay.kitsu.domain.service.withTemplate
import dev.loklifay.kitsu.ui.navigation.EqualizerRoute
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Edits one output's profile; changes are stored at once and pushed live when that output is playing.
 * Plain numbers go through [updateProfile].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EqualizerViewModel @Inject constructor(
    private val deviceProfileDao: DeviceProfileDao,
    private val eqPresetDao: EqPresetDao,
    private val audioEffectsService: AudioEffectsService,
    private val eqCurveFileService: EqCurveFileService,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val profileSeed: DeviceProfileSeed,
    dynamicsProcessingManager: DynamicsProcessingManager,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val address: String = savedStateHandle.toRoute<EqualizerRoute>().address
        ?: audioEffectsService.activeAddress.value

    init {
        // The built-in outputs have no "add profile" step; the row is created on first open.
        viewModelScope.launch { profileSeed.ensure(address) }
    }

    private val _curveFileResults = MutableSharedFlow<CurveFileResult>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** How the last export or import of a curve file went, for the screen to report. */
    val curveFileResults: SharedFlow<CurveFileResult> = _curveFileResults

    private val _probeResults = MutableSharedFlow<AudioEffectAvailability?>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** What the last engine probe found, or null when there was no session to ask on. */
    val probeResults: SharedFlow<AudioEffectAvailability?> = _probeResults

    private val _templateResults = MutableSharedFlow<AppliedTemplate>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** A template just written over the profile, with the profile as it was, for the undo toast. */
    val templateResults: SharedFlow<AppliedTemplate> = _templateResults

    fun probeEngines() {
        viewModelScope.launch { _probeResults.emit(audioEffectsService.probeEngines()) }
    }

    val profile: StateFlow<DeviceProfileEntity?> = deviceProfileDao.getAllProfiles()
        .map { profiles -> profiles.firstOrNull { it.deviceAddress == address } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_MS), null)

    /** The ten canonical centre frequencies the stored curve is expressed in. */
    val frequencies: IntArray = EqualizerManager.TARGET_FREQUENCIES

    val builtInPresetNames: List<String> = EqualizerManager.PRESETS.map { it.name }

    /** The user's saved curves; they follow the built-in ones in the same list. */
    val userPresetNames: StateFlow<List<String>> = eqPresetDao.observeAll()
        .map { presets -> presets.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_MS), emptyList())

    val autoEqCorrection: StateFlow<AutoEqCorrection?> =
        combine(profile, eqPresetDao.observeAll(), ::autoEqCorrectionOf)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_MS), null)

    val dynamicsPresetNames: List<String> = DynamicsProcessingManager.PRESETS.map { it.name }

    val dynamicsAvailable: Boolean = dynamicsProcessingManager.isAvailable

    /** False until something has played: the effects chain needs a live audio session to exist. */
    val effectsAttached: StateFlow<Boolean> = audioEffectsService.isAttached

    /** While an external equalizer holds the session, no platform engine of this profile is attached. */
    val externalEqualizer: StateFlow<Boolean> = userPreferencesRepository.playbackPreferences
        .map { it.externalEqualizer }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_MS), false)

    /** Controls for an engine the device does not have do nothing. */
    val effectAvailability: StateFlow<AudioEffectAvailability> = audioEffectsService.availability

    /** The parametric curve is the app's own DSP and needs no vendor effect. */
    val parametricBands: StateFlow<List<ParametricBand>> = profile
        .map { decodeParametricBands(it?.parametricBands ?: EMPTY_BANDS) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_MS), emptyList())

    /** Levels shown on the sliders: the named preset's curve, or the stored custom one. */
    val bandLevels: StateFlow<List<Int>> = profile
        .map { it?.let(::levelsOf) ?: EqualizerManager.PRESETS.first().bandLevels }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(SUBSCRIPTION_MS),
            EqualizerManager.PRESETS.first().bandLevels,
        )

    /** Any field of the profile the screen names, brought inside its range on the way. */
    fun updateProfile(transform: (DeviceProfileEntity) -> DeviceProfileEntity) = edit { transform(it).clamped() }

    /** A profile that has never been parametric starts from the curve it already sounds like. */
    fun setEqMode(mode: String) = edit { current ->
        val seeded = mode == AudioEffectsService.EQ_MODE_PARAMETRIC &&
            decodeParametricBands(current.parametricBands).isEmpty()
        current.copy(
            eqMode = mode,
            parametricBands = if (seeded) {
                encodeParametricBands(EqualizerManager.parametricBandsOf(levelsOf(current)))
            } else {
                current.parametricBands
            },
        )
    }

    /** One band, changed by whichever field the editor was showing; the ranges are clamped here. */
    fun updateBand(index: Int, transform: (ParametricBand) -> ParametricBand) = editBands { bands ->
        bands.mapIndexed { position, band -> if (position == index) transform(band).clamped() else band }
    }

    fun addBand() = editBands { it + ParametricBand.DEFAULT }

    fun removeBand(index: Int) = editBands { bands ->
        bands.filterIndexed { position, _ -> position != index }
    }

    /**
     * A preset writes both curves, so switching modes does not change the sound.
     * A name missing from the built-in list is one of the user's own.
     */
    fun selectPreset(name: String) {
        viewModelScope.launch {
            val builtIn = EqualizerManager.findPreset(name)
            val saved = if (builtIn == null) eqPresetDao.getByName(name) ?: return@launch else null
            val levels = builtIn?.bandLevels
                ?: decodeBandLevels(checkNotNull(saved).bandLevels)
                ?: EqualizerManager.PRESETS.first().bandLevels
            val bands = if (builtIn != null) {
                EqualizerManager.parametricBandsOf(levels)
            } else {
                decodeParametricBands(checkNotNull(saved).parametricBands)
            }
            applyEdit {
                it.copy(
                    eqPreset = name,
                    customBandLevels = encodeBandLevels(levels),
                    parametricBands = encodeParametricBands(bands),
                )
            }
        }
    }

    /** Dragging a single band turns the curve into a custom one. */
    fun setBandLevel(bandIndex: Int, levelMb: Int) = edit { current ->
        if (bandIndex !in 0 until EqualizerManager.BAND_COUNT) return@edit current
        val levels = levelsOf(current).toMutableList()
        levels[bandIndex] = levelMb.coerceIn(MIN_LEVEL_MB, MAX_LEVEL_MB)
        current.copy(
            eqPreset = AudioEffectsService.CUSTOM_PRESET,
            customBandLevels = encodeBandLevels(levels),
            parametricBands = encodeParametricBands(EqualizerManager.parametricBandsOf(levels)),
        )
    }

    fun resetBands() = selectPreset(EqualizerManager.PRESETS.first().name)

    fun selectDynamicsPreset(name: String) = edit { it.copy(dynamicsPreset = name, dynamicsEnabled = true) }

    fun setOutputMode(mode: OutputMode) = edit { it.copy(outputMode = mode.key) }

    /** A blank key follows the playback settings. */
    fun setReplayGainOverride(key: String) = edit { it.copy(replayGainMode = key) }

    fun setProcessingOutputOverride(key: String) = edit { it.copy(processingOutput = key) }

    fun applyTemplate(template: OutputTemplate) {
        viewModelScope.launch {
            var before: DeviceProfileEntity? = null
            applyEdit { current ->
                before = current
                current.withTemplate(template)
            }
            before?.let { _templateResults.emit(AppliedTemplate(template, it)) }
        }
    }

    fun restore(profile: DeviceProfileEntity) = edit { profile }

    /** Saving over a name the user already used replaces that curve; a built-in name is refused. */
    fun savePreset(name: String) {
        val trimmed = name.trim()
        if (!isPresetNameAllowed(trimmed)) return
        viewModelScope.launch {
            val current = profile.filterNotNull().first()
            eqPresetDao.upsert(
                EqPresetEntity(
                    name = trimmed,
                    bandLevels = encodeBandLevels(levelsOf(current)),
                    parametricBands = current.parametricBands,
                ),
            )
            applyEdit { it.copy(eqPreset = trimmed) }
        }
    }

    fun deletePreset(name: String) {
        viewModelScope.launch {
            eqPresetDao.deleteByName(name)
            // The curve stays; only the preset label goes back to custom.
            if (profile.value?.eqPreset == name) applyEdit { it.copy(eqPreset = AudioEffectsService.CUSTOM_PRESET) }
        }
    }

    /** A built-in name is taken, and a blank one names nothing; the user's own may be written over. */
    fun isPresetNameAllowed(name: String): Boolean {
        val trimmed = name.trim()
        return trimmed.isNotEmpty() &&
            trimmed != AudioEffectsService.CUSTOM_PRESET &&
            EqualizerManager.findPreset(trimmed) == null
    }

    fun exportCurve(uri: Uri) {
        viewModelScope.launch {
            val current = profile.filterNotNull().first()
            val written = eqCurveFileService.export(uri, current.toCurve(levelsOf(current)))
            _curveFileResults.emit(if (written) CurveFileResult.Exported else CurveFileResult.Failed)
        }
    }

    /** The file says how something sounded, not on what: it lands on the profile that is open. */
    fun importCurve(uri: Uri) {
        viewModelScope.launch {
            val imported = eqCurveFileService.import(uri) ?: run {
                _curveFileResults.emit(CurveFileResult.Failed)
                return@launch
            }
            when (imported) {
                is ImportedCurve.Kitsu -> applyEdit { it.withCurve(imported.curve) }
                is ImportedCurve.AutoEq -> {
                    val name = EqualizerManager.autoEqPresetName(imported.name, eqPresetDao.getAll())
                    eqPresetDao.upsert(
                        EqPresetEntity(
                            name = name,
                            bandLevels = encodeBandLevels(EqualizerManager.graphicLevelsOf(imported.bands)),
                            parametricBands = encodeParametricBands(imported.bands),
                            source = EqPresetEntity.SOURCE_AUTOEQ,
                        ),
                    )
                    applyEdit { it.withAutoEq(name, imported.bands) }
                }
            }
            _curveFileResults.emit(CurveFileResult.Imported(imported.name))
        }
    }

    private fun editBands(transform: (List<ParametricBand>) -> List<ParametricBand>) = edit { current ->
        current.copy(
            parametricBands = encodeParametricBands(transform(decodeParametricBands(current.parametricBands))),
        )
    }

    private fun edit(transform: (DeviceProfileEntity) -> DeviceProfileEntity) {
        viewModelScope.launch { applyEdit(transform) }
    }

    private val editLock = Mutex()

    private suspend fun applyEdit(transform: (DeviceProfileEntity) -> DeviceProfileEntity) {
        editLock.withLock {
            // Read from the table: [profile] lags behind a write, so two quick edits would lose the first.
            val current = deviceProfileDao.getProfileByAddress(address) ?: profile.filterNotNull().first()
            deviceProfileDao.update(transform(current))
        }
        if (audioEffectsService.activeAddress.value == address) {
            audioEffectsService.reapplyActiveProfile()
        }
    }

    /** Always ten bands; a stored curve of another length would index out of range. */
    private fun levelsOf(profile: DeviceProfileEntity): List<Int> = (
        EqualizerManager.findPreset(profile.eqPreset)?.bandLevels
            ?: decodeBandLevels(profile.customBandLevels)
            ?: EqualizerManager.PRESETS.first().bandLevels
        ).let(EqualizerManager::tenBandLevels)

    companion object {
        /** Millibel range the presets are authored in; the device's own range clamps it on apply. */
        const val MIN_LEVEL_MB = -1500
        const val MAX_LEVEL_MB = 1500

        /** Android's AudioEffect strength scale. */
        const val MAX_STRENGTH = 1000

        /** Playback speed in percent, the same range the wheel in the player menu offers. */
        const val MIN_SPEED_PERCENT = 50
        const val MAX_SPEED_PERCENT = 200
        const val DEFAULT_SPEED_PERCENT = 100

        /** How far the A/V-sync offset reaches in either direction. */
        const val MAX_DELAY_MS = 500

        private const val SUBSCRIPTION_MS = 5_000L
        private const val EMPTY_BANDS = "[]"
    }
}

data class AppliedTemplate(val template: OutputTemplate, val previous: DeviceProfileEntity)

/** What happened to a curve file, so the screen can say which of the three things it was. */
sealed interface CurveFileResult {
    data object Exported : CurveFileResult
    data class Imported(val name: String) : CurveFileResult
    data object Failed : CurveFileResult
}

/** Every number the screen can set, held inside the range the audio chain accepts. */
private fun DeviceProfileEntity.clamped() = copy(
    bassBoost = bassBoost.coerceIn(0, EqualizerViewModel.MAX_STRENGTH),
    virtualizer = virtualizer.coerceIn(0, EqualizerViewModel.MAX_STRENGTH),
    balance = balance.coerceIn(AudioDspConfig.MIN_BALANCE, AudioDspConfig.MAX_BALANCE),
    outputGain = outputGain.coerceIn(0, AudioDspConfig.MAX_GAIN_PERCENT),
    crossfeed = CrossfeedPreset.fromKey(crossfeed).key,
    outputMode = OutputMode.fromKey(outputMode).key,
    replayGainMode = OutputPolicy.replayGainOverride(replayGainMode)?.key.orEmpty(),
    processingOutput = OutputPolicy.processingOutputOverride(processingOutput)?.key.orEmpty(),
    playbackSpeed = playbackSpeed.coerceIn(
        EqualizerViewModel.MIN_SPEED_PERCENT,
        EqualizerViewModel.MAX_SPEED_PERCENT,
    ),
    bluetoothDelayMs = bluetoothDelayMs.coerceIn(
        -EqualizerViewModel.MAX_DELAY_MS,
        EqualizerViewModel.MAX_DELAY_MS,
    ),
)

private fun DeviceProfileEntity.toCurve(levels: List<Int>) = EqCurve(
    name = eqPreset,
    eqMode = eqMode,
    bandLevels = levels,
    parametricBands = decodeParametricBands(parametricBands),
    mono = monoOutput,
    balance = balance,
    outputGain = outputGain,
    crossfeed = crossfeed,
)

private fun DeviceProfileEntity.withCurve(curve: EqCurve) = copy(
    eqMode = curve.eqMode,
    eqPreset = AudioEffectsService.CUSTOM_PRESET,
    customBandLevels = encodeBandLevels(curve.bandLevels),
    parametricBands = encodeParametricBands(curve.parametricBands),
    monoOutput = curve.mono,
    balance = curve.balance,
    outputGain = curve.outputGain,
    crossfeed = curve.crossfeed,
).clamped()

/** Both curves, as [EqualizerViewModel.selectPreset] writes them, so the graphic mode has its approximation. */
private fun DeviceProfileEntity.withAutoEq(presetName: String, bands: List<ParametricBand>) = copy(
    eqMode = AudioEffectsService.EQ_MODE_PARAMETRIC,
    eqPreset = presetName,
    customBandLevels = encodeBandLevels(EqualizerManager.graphicLevelsOf(bands)),
    parametricBands = encodeParametricBands(bands),
)

/** The AutoEQ correction the profile is set to, and whether its bands have been moved since. */
data class AutoEqCorrection(val model: String, val modified: Boolean)

internal fun autoEqCorrectionOf(profile: DeviceProfileEntity?, presets: List<EqPresetEntity>): AutoEqCorrection? {
    if (profile?.eqMode != AudioEffectsService.EQ_MODE_PARAMETRIC) return null
    val preset = presets.firstOrNull { it.name == profile.eqPreset && it.source == EqPresetEntity.SOURCE_AUTOEQ }
        ?: return null
    val modified = decodeParametricBands(profile.parametricBands) != decodeParametricBands(preset.parametricBands)
    return AutoEqCorrection(model = preset.name, modified = modified)
}
