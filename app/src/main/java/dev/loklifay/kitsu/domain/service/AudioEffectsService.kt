@file:Suppress("DEPRECATION")

package dev.loklifay.kitsu.domain.service

import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Build
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import dev.loklifay.kitsu.domain.model.EqualizerPreset
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.decodeBandLevels
import dev.loklifay.kitsu.domain.model.decodeParametricBands
import dev.loklifay.kitsu.util.KitsuLog
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Platform effects for the active output's profile. Engines are built off the caller thread (construction
 * is a synchronous binder call into vendor code); what the device lacks is served by [AudioDspSettings].
 */
// Vendor AudioEffect implementations throw all sorts of unchecked exceptions (and some devices
// have no effect engine at all); every call site degrades to "effect unavailable" instead.
@Suppress("TooGenericExceptionCaught")
@Singleton
class AudioEffectsService @Inject constructor(
    private val dynamicsProcessingManager: DynamicsProcessingManager,
    private val dspSettings: AudioDspSettings,
    private val deviceProfileDao: DeviceProfileDao,
    private val userPreferencesRepository: UserPreferencesRepository,
) {

    /** Serialises vendor calls and keeps them off the calling thread. */
    private val effectsContext = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + effectsContext)

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    private var audioSessionId: Int = 0

    /** An external equalizer holds the session, and the profile's platform engines stay off it. */
    private var externalControl = false

    /** False in the pure and battery output modes: nothing of the profile's processing may touch the sound. */
    private var processingAllowed = true

    /** False until something has played: ExoPlayer has no audio session before that. */
    private val _isAttached = MutableStateFlow(false)
    val isAttached: StateFlow<Boolean> = _isAttached.asStateFlow()

    /** What the platform claims to implement; asked once, it cannot change at runtime. */
    private val platformEffects: List<AudioEffect.Descriptor>? by lazy { queryPlatformEffects() }

    private val platformEffectTypes: Set<UUID> by lazy {
        platformEffects?.mapTo(mutableSetOf()) { it.type } ?: KNOWN_EFFECT_TYPES
    }

    /** How the device names the engines this app can use; null when the list is unreadable. */
    val platformEngineNames: List<String>? by lazy {
        platformEffects?.filter { it.type in KNOWN_EFFECT_TYPES }?.map { it.name }
    }

    /** Engines the device listed and then refused to build; restored from disk, so it survives. */
    private val refusedEngines = mutableSetOf<UUID>()

    /**
     * Effects the device can actually give: the platform's list minus the engines it refused to build.
     * Starts as "everything might be there" (the answer for an unreadable list); the binder call runs in [init].
     */
    private val _availability = MutableStateFlow(AudioEffectAvailability())
    val availability: StateFlow<AudioEffectAvailability> = _availability.asStateFlow()

    /** Null until the media service names an output; from then on that output's row is followed. */
    private val selectedAddress = MutableStateFlow<String?>(null)

    /** What the engines are built for. */
    private var profileInForce: DeviceProfileEntity? = null

    /**
     * The output in force and its profile, published together once the engines follow them. Playback speed and
     * the A/V-sync offset belong to the player in the media service.
     */
    private val _activeOutput = MutableStateFlow(ActiveProfile())
    val activeOutput: StateFlow<ActiveProfile> = _activeOutput.asStateFlow()

    private val _engines = MutableStateFlow(ActiveEngines())
    val engines: StateFlow<ActiveEngines> = _engines.asStateFlow()

    init {
        scope.launch {
            refusedEngines += readRefusedEngines()
            _availability.value = availabilityNow()
        }
        scope.launch { followSelectedOutput() }
    }

    /** Binds the chain to the player's audio session; returns before any vendor call is made. */
    fun attachToSession(sessionId: Int) {
        scope.launch {
            if (sessionId == audioSessionId) return@launch
            releaseEngines()
            audioSessionId = sessionId
            _isAttached.value = sessionId != 0
            syncEngines()
        }
    }

    /** Releases every engine before the audio session goes away. */
    fun release() {
        scope.launch {
            releaseEngines()
            audioSessionId = 0
            _isAttached.value = false
        }
    }

    /**
     * Makes [address] the active output; its stored profile is applied and then followed through edits and deletion.
     * A missing or switched-off profile silences the chain, so the previous device's curve does not carry over.
     */
    fun selectOutput(address: String) {
        selectedAddress.value = address
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followSelectedOutput() {
        selectedAddress.filterNotNull()
            .flatMapLatest { address ->
                deviceProfileDao.observeProfileByAddress(address).map { ActiveProfile(address, it) }
            }
            // Every connection rewrites lastConnected, which changes nothing that plays.
            .distinctUntilChanged { old, new ->
                old.address == new.address &&
                    old.profile?.copy(lastConnected = 0) == new.profile?.copy(lastConnected = 0)
            }
            .collect(::applyProfile)
    }

    fun setExternalControl(enabled: Boolean) {
        scope.launch {
            if (enabled == externalControl) return@launch
            externalControl = enabled
            syncEngines()
        }
    }

    fun setProcessingAllowed(allowed: Boolean) {
        scope.launch {
            if (allowed == processingAllowed) return@launch
            processingAllowed = allowed
            syncEngines()
        }
    }

    /**
     * Asks the three optional engines again, forgetting earlier refusals: a system update or another app's
     * hold may change the answer. Null without an audio session.
     */
    suspend fun probeEngines(): AudioEffectAvailability? = withContext(effectsContext) {
        if (audioSessionId == 0) return@withContext null
        releaseEngines()
        refusedEngines.clear()
        probe("Equalizer", AudioEffect.EFFECT_TYPE_EQUALIZER) { Equalizer(0, audioSessionId) }
        probe("BassBoost", AudioEffect.EFFECT_TYPE_BASS_BOOST) { BassBoost(0, audioSessionId) }
        probe("Virtualizer", AudioEffect.EFFECT_TYPE_VIRTUALIZER) { Virtualizer(0, audioSessionId) }
        storeRefusedEngines()
        syncEngines()
        availabilityNow().also { _availability.value = it }
    }

    private fun <T : AudioEffect> probe(name: String, type: UUID, build: () -> T) {
        created(name, type, build)?.let { effect -> guarded("release the $name") { effect.release() } }
    }

    private fun applyProfile(active: ActiveProfile) {
        profileInForce = active.profile
        syncEngines()
        _activeOutput.value = active
    }

    private fun syncEngines() {
        val profile = profileInForce?.takeIf { it.isActive && processingAllowed }
        // The platform equalizer steps aside in parametric mode: two equalizers would stack.
        val platform = !externalControl
        val graphic = platform && profile != null && profile.eqMode != EQ_MODE_PARAMETRIC
        val bassStrength = profile?.bassBoost?.coerceIn(0, MAX_EFFECT_STRENGTH) ?: 0
        val virtualizerStrength = profile?.virtualizer?.coerceIn(0, MAX_EFFECT_STRENGTH) ?: 0

        equalizer = engine(equalizer, graphic, AudioEffect.EFFECT_TYPE_EQUALIZER, "Equalizer") {
            Equalizer(0, audioSessionId)
        }
        bassBoost = engine(bassBoost, platform && bassStrength > 0, AudioEffect.EFFECT_TYPE_BASS_BOOST, "BassBoost") {
            BassBoost(0, audioSessionId)
        }
        virtualizer = engine(
            virtualizer,
            platform && virtualizerStrength > 0,
            AudioEffect.EFFECT_TYPE_VIRTUALIZER,
            "Virtualizer",
        ) {
            Virtualizer(0, audioSessionId)
        }
        dynamicsProcessingManager.apply(
            audioSessionId,
            profile?.dynamicsPreset?.takeIf { platform && profile.dynamicsEnabled },
        )

        if (profile != null && graphic) writeBandLevels(bandLevelsOf(profile))
        // Levels first, switch second: some vendor engines drop pending band writes when the effect
        // is toggled, so enabling last is the order that survives them all.
        guarded("enable the equalizer") { equalizer?.enabled = true }
        guarded("set the bass boost strength") {
            bassBoost?.setStrength(bassStrength.toShort())
            bassBoost?.enabled = true
        }
        guarded("set the virtualizer strength") {
            virtualizer?.setStrength(virtualizerStrength.toShort())
            virtualizer?.enabled = true
        }

        _engines.value = ActiveEngines(
            equalizer = equalizer != null,
            bassBoost = bassBoost != null,
            virtualizer = virtualizer != null,
            dynamics = dynamicsProcessingManager.isRunning,
        )
        publishDsp(profile, bassStrength, virtualizerStrength)
    }

    /**
     * Gives the app's own filters what the device has no engine for ([syncEngines] has just asked),
     * so a platform effect and the app's own never work on the same signal.
     */
    private fun publishDsp(profile: DeviceProfileEntity?, bassStrength: Int, virtualizerStrength: Int) {
        fun platformHas(type: UUID) = !externalControl && has(type)
        val config = if (profile == null) {
            AudioDspConfig.NEUTRAL
        } else {
            AudioDspConfig(
                bands = if (profile.eqMode == EQ_MODE_PARAMETRIC) {
                    decodeParametricBands(profile.parametricBands)
                } else {
                    emptyList()
                },
                mono = profile.monoOutput,
                balance = profile.balance,
                gainPercent = profile.outputGain,
                bassBoost = if (platformHas(AudioEffect.EFFECT_TYPE_BASS_BOOST)) 0 else bassStrength,
                virtualizer = if (platformHas(AudioEffect.EFFECT_TYPE_VIRTUALIZER)) 0 else virtualizerStrength,
                crossfeed = if (crossfeedApplies(profile.deviceAddress)) {
                    CrossfeedPreset.fromKey(profile.crossfeed)
                } else {
                    CrossfeedPreset.OFF
                },
            )
        }
        // The processor rebuilds its filters on any new object, so an equal one is skipped.
        if (dspSettings.config != config) dspSettings.config = config
    }

    private fun <T : AudioEffect> engine(current: T?, wanted: Boolean, type: UUID, name: String, build: () -> T): T? {
        if (!wanted || audioSessionId == 0) {
            current?.let { effect -> guarded("release the $name") { effect.release() } }
            return null
        }
        return current ?: created(name, type, build)
    }

    /**
     * A device that never listed the engine or refused to build it does not have it; not a failure for the log.
     * Remembered so the equalizer screen can say so before playback.
     */
    private fun <T : AudioEffect> created(name: String, type: UUID, build: () -> T): T? {
        if (type !in platformEffectTypes || type in refusedEngines) {
            KitsuLog.i(TAG, "$name is not implemented on this device")
            return null
        }
        return try {
            build().apply { enabled = false }
        } catch (e: Exception) {
            KitsuLog.i(TAG, "$name is not implemented on this device: ${e.message}")
            refuse(type)
            null
        }
    }

    private fun releaseEngines() {
        // Each release is isolated so one failure leaves no effect attached to a dead session.
        guarded("release the Equalizer") { equalizer?.release() }
        guarded("release the BassBoost") { bassBoost?.release() }
        guarded("release the Virtualizer") { virtualizer?.release() }
        dynamicsProcessingManager.release()

        equalizer = null
        bassBoost = null
        virtualizer = null
        _engines.value = ActiveEngines()
    }

    private fun refuse(type: UUID) {
        refusedEngines += type
        _availability.value = availabilityNow()
        scope.launch { storeRefusedEngines() }
    }

    private fun availabilityNow() = AudioEffectAvailability(
        equalizer = has(AudioEffect.EFFECT_TYPE_EQUALIZER),
        bassBoost = has(AudioEffect.EFFECT_TYPE_BASS_BOOST),
        virtualizer = has(AudioEffect.EFFECT_TYPE_VIRTUALIZER),
    )

    private fun has(type: UUID) = type in platformEffectTypes && type !in refusedEngines

    /**
     * A name the built-in list does not know is one of the user's presets, and its curve was
     * written onto the profile when it was picked.
     */
    private fun bandLevelsOf(profile: DeviceProfileEntity): List<Int> =
        EqualizerManager.findPreset(profile.eqPreset)?.bandLevels
            ?: decodeBandLevels(profile.customBandLevels)
            ?: EqualizerManager.PRESETS.first().bandLevels

    /** Spreads the canonical ten bands over however many the device's engine actually exposes. */
    private fun writeBandLevels(bands: List<Int>) {
        val eq = equalizer ?: return
        guarded("write the equalizer bands") {
            val bandCount = eq.numberOfBands.toInt()
            val levels = EqualizerManager.mapPresetToDeviceBands(
                EqualizerPreset(name = CUSTOM_PRESET, bandLevels = bands),
                bandCount,
            )
            val minLevel = eq.bandLevelRange[0].toInt()
            val maxLevel = eq.bandLevelRange[1].toInt()
            for (i in 0 until bandCount) {
                eq.setBandLevel(i.toShort(), levels[i].coerceIn(minLevel, maxLevel).toShort())
            }
        }
    }

    /** Every vendor effect call can throw; losing one setting beats taking playback down with it. */
    private inline fun guarded(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Failed to $what", e, category = ErrorCategory.PLAYBACK)
        }
    }

    /** An unreadable list must not hide a working effect, so it reads as "everything might be there". */
    private fun queryPlatformEffects(): List<AudioEffect.Descriptor>? = try {
        AudioEffect.queryEffects()?.toList()
    } catch (e: Exception) {
        KitsuLog.w(TAG, "Could not list the platform audio effects", e, category = ErrorCategory.PLAYBACK)
        null
    }

    /**
     * Stored as `fingerprint|uuid,uuid`; the answer belongs to the firmware, so a system update asks again.
     */
    private suspend fun readRefusedEngines(): Set<UUID> {
        val stored = userPreferencesRepository.readPreference(PreferenceKeys.REFUSED_AUDIO_EFFECTS, "")
        val parts = stored.split(FINGERPRINT_SEPARATOR, limit = 2)
        if (parts.size != 2 || parts[0] != Build.FINGERPRINT) return emptySet()
        return parts[1].split(TYPE_SEPARATOR).mapNotNullTo(mutableSetOf(), ::parseUuid)
    }

    private suspend fun storeRefusedEngines() {
        val stored = Build.FINGERPRINT + FINGERPRINT_SEPARATOR + refusedEngines.joinToString(TYPE_SEPARATOR)
        userPreferencesRepository.updatePreference(PreferenceKeys.REFUSED_AUDIO_EFFECTS, stored)
    }

    private fun parseUuid(value: String): UUID? = try {
        UUID.fromString(value)
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        private const val TAG = "AudioEffectsService"

        /** Android AudioEffect strength scale (0..1000 per the platform API). */
        private const val MAX_EFFECT_STRENGTH = 1000

        private const val FINGERPRINT_SEPARATOR = "|"
        private const val TYPE_SEPARATOR = ","

        /** Addresses of the outputs that are not Bluetooth and so have no MAC of their own. */
        const val SPEAKER_ADDRESS = "speaker"
        const val WIRED_ADDRESS = "wired"
        const val USB_ADDRESS = "usb"

        /** Crossfeed stands in for speakers, so the phone's own speaker has nothing to gain from it. */
        fun crossfeedApplies(address: String) = address != SPEAKER_ADDRESS

        /** `eqPreset` value meaning "the band levels in `customBandLevels`, not a named preset". */
        const val CUSTOM_PRESET = "custom"

        /** `eqMode` values: the platform equalizer, or this app's own parametric DSP. */
        const val EQ_MODE_GRAPHIC = "graphic"
        const val EQ_MODE_PARAMETRIC = "parametric"

        /** The engines this app can use, and what an unreadable platform list stands in for. */
        // EFFECT_TYPE_DYNAMICS_PROCESSING is a static field read at runtime, absent below API 28.
        private val KNOWN_EFFECT_TYPES: Set<UUID> = setOfNotNull(
            AudioEffect.EFFECT_TYPE_EQUALIZER,
            AudioEffect.EFFECT_TYPE_BASS_BOOST,
            AudioEffect.EFFECT_TYPE_VIRTUALIZER,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING else null,
        )
    }
}

/** An output and its stored profile, null when it has none. */
data class ActiveProfile(
    val address: String = AudioEffectsService.SPEAKER_ADDRESS,
    val profile: DeviceProfileEntity? = null,
)

data class ActiveEngines(
    val equalizer: Boolean = false,
    val bassBoost: Boolean = false,
    val virtualizer: Boolean = false,
    val dynamics: Boolean = false,
)

data class AudioEffectAvailability(
    val equalizer: Boolean = true,
    val bassBoost: Boolean = true,
    val virtualizer: Boolean = true,
)
