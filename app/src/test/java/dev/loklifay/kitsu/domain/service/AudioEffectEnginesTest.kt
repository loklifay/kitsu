package dev.loklifay.kitsu.domain.service

import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.os.Build
import android.os.Parcel
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import dev.loklifay.kitsu.util.KitsuLog
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Optional
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioEffect

/**
 * Engines are vendor code in every track's audio path, so a profile nobody switched on must build none.
 * A phone that lists an engine but refuses to build it simply lacks it; that is no warning for the user's log.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowCountingAudioEffect::class, ShadowCountingEqualizer::class])
class AudioEffectEnginesTest {

    private val stored = MutableStateFlow(emptyMap<String, DeviceProfileEntity>())
    private val dao = mockk<DeviceProfileDao> {
        every { observeProfileByAddress(any()) } answers {
            val address = firstArg<String>()
            stored.map { it[address] }
        }
    }
    private val dspSettings = AudioDspSettings()
    private val storedRefusals = CompletableDeferred<String>()
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true) {
        coEvery { readPreference(PreferenceKeys.REFUSED_AUDIO_EFFECTS, "") } returns ""
        coEvery { updatePreference(PreferenceKeys.REFUSED_AUDIO_EFFECTS, any()) } answers {
            storedRefusals.complete(secondArg())
            Unit
        }
    }
    private val logged = mutableListOf<String>()

    @Before
    fun setUp() {
        ShadowAudioEffect.reset()
        BuiltEngines.reset()
        ShadowAudioEffect.addEffect(descriptor(AudioEffect.EFFECT_TYPE_EQUALIZER))
        ShadowAudioEffect.addEffect(descriptor(AudioEffect.EFFECT_TYPE_BASS_BOOST))
        KitsuLog.installSink { severity, _, _, message, _ -> logged += "$severity $message" }
    }

    @After
    fun tearDown() = KitsuLog.installSink { _, _, _, _, _ -> }

    @Test
    fun `a switched-off profile builds no engine at all`() = runTest {
        store(profile(isActive = false))
        val service = service()

        service.attached(SESSION_ID)
        service.selected(ADDRESS)

        assertEquals(emptyList<UUID>(), BuiltEngines.built)
    }

    @Test
    fun `a graphic profile builds the equalizer and nothing beside it`() = runTest {
        store(profile())
        val service = service()

        service.attached(SESSION_ID)
        service.selected(ADDRESS)

        assertEquals(listOf(AudioEffect.EFFECT_TYPE_EQUALIZER), BuiltEngines.built)
    }

    @Test
    fun `an engine the device refuses is asked once, remembered, and kept out of the log`() = runTest {
        BuiltEngines.refused = AudioEffect.EFFECT_TYPE_BASS_BOOST
        store(profile(eqMode = AudioEffectsService.EQ_MODE_PARAMETRIC, bassBoost = HALF_STRENGTH))
        val service = service()

        service.attached(SESSION_ID)
        service.selected(ADDRESS)
        service.selected(ADDRESS)

        assertEquals(listOf(AudioEffect.EFFECT_TYPE_BASS_BOOST), BuiltEngines.built)
        assertFalse(service.availability.value.bassBoost)
        assertEquals(emptyList<String>(), logged)
        assertEquals("${Build.FINGERPRINT}|${AudioEffect.EFFECT_TYPE_BASS_BOOST}", storedRefusals.await())
    }

    @Test
    fun `what the device has no engine for is handed to the app's own filters`() = runTest {
        store(profile(bassBoost = HALF_STRENGTH, virtualizer = HALF_STRENGTH))
        val service = service()

        service.attached(SESSION_ID)
        service.selected(ADDRESS)

        // The platform lists a bass boost engine and no virtualizer, so only the second is ours.
        assertEquals(0, dspSettings.config.bassBoost)
        assertEquals(HALF_STRENGTH, dspSettings.config.virtualizer)
    }

    /** Crossfeed stands in for a pair of speakers, which the phone's own speaker already is. */
    @Test
    fun `crossfeed reaches the filters on headphones and never on the phone speaker`() = runTest {
        store(profile(crossfeed = CrossfeedPreset.CHU_MOY.key))
        store(profile(address = AudioEffectsService.WIRED_ADDRESS, crossfeed = CrossfeedPreset.CHU_MOY.key))
        val service = service()
        service.attached(SESSION_ID)

        service.selected(ADDRESS)
        assertEquals(CrossfeedPreset.OFF, dspSettings.config.crossfeed)

        service.selected(AudioEffectsService.WIRED_ADDRESS)
        assertEquals(CrossfeedPreset.CHU_MOY, dspSettings.config.crossfeed)
    }

    @Test
    fun `an engine that refuses hands its slider to the app's own filters too`() = runTest {
        BuiltEngines.refused = AudioEffect.EFFECT_TYPE_BASS_BOOST
        store(profile(bassBoost = HALF_STRENGTH))
        val service = service()

        service.attached(SESSION_ID)
        service.selected(ADDRESS)

        assertEquals(HALF_STRENGTH, dspSettings.config.bassBoost)
    }

    @Test
    fun `the probe asks again for an engine that was refused before`() = runTest {
        BuiltEngines.refused = AudioEffect.EFFECT_TYPE_BASS_BOOST
        store(profile(bassBoost = HALF_STRENGTH))
        val service = service()
        service.attached(SESSION_ID)
        service.selected(ADDRESS)
        // The platform reports the engine as available again.
        BuiltEngines.reset()

        val found = service.probeEngines()

        assertTrue(AudioEffect.EFFECT_TYPE_BASS_BOOST in BuiltEngines.built)
        assertEquals(AudioEffectAvailability(equalizer = true, bassBoost = true, virtualizer = false), found)
        // The engine is back, so the app's own filters step aside again.
        assertEquals(0, dspSettings.config.bassBoost)
    }

    @Test
    fun `there is nothing to probe before playback has started`() = runTest {
        assertNull(service().probeEngines())
    }

    @Test
    fun `an output read late does not overtake the one selected after it`() = runTest {
        val reading = CompletableDeferred<Unit>()
        val released = CompletableDeferred<Unit>()
        every { dao.observeProfileByAddress(BUDS) } returns flow {
            reading.complete(Unit)
            released.await()
            emit(profile(address = BUDS, outputGain = HALF_GAIN))
        }
        store(profile(address = AudioEffectsService.WIRED_ADDRESS, outputGain = QUARTER_GAIN))
        val service = service()

        service.selectOutput(BUDS)
        reading.await()
        service.selected(AudioEffectsService.WIRED_ADDRESS)
        released.complete(Unit)
        // One task at a time on the chain's thread: once the probe is through, a late read would have landed.
        service.probeEngines()

        assertEquals(AudioEffectsService.WIRED_ADDRESS, service.activeOutput.value.address)
        assertEquals(AudioEffectsService.WIRED_ADDRESS, service.activeOutput.value.profile?.deviceAddress)
        assertEquals(QUARTER_GAIN, dspSettings.config.gainPercent)
    }

    @Test
    fun `deleting the active output's profile leaves the chain neutral`() = runTest {
        store(profile(address = BUDS, outputGain = HALF_GAIN))
        val service = service()
        service.selected(BUDS)

        stored.value = emptyMap()
        service.activeOutput.first { it.profile == null }

        assertEquals(AudioDspConfig.NEUTRAL, dspSettings.config)
    }

    @Test
    fun `a profile stored for the active output applies at once`() = runTest {
        val service = service()
        service.selected(BUDS)

        store(profile(address = BUDS, outputGain = HALF_GAIN))
        service.activeOutput.first { it.profile != null }

        assertEquals(HALF_GAIN, dspSettings.config.gainPercent)
    }

    /** The chain works its own thread, so a test waits for the session before it asks anything. */
    private suspend fun AudioEffectsService.attached(sessionId: Int) {
        attachToSession(sessionId)
        isAttached.first { it }
    }

    /** Waits until the chain has applied whatever is stored for [address]. */
    private suspend fun AudioEffectsService.selected(address: String) {
        selectOutput(address)
        activeOutput.first { it.address == address && it.profile == stored.value[address] }
    }

    private fun store(profile: DeviceProfileEntity) {
        stored.value += profile.deviceAddress to profile
    }

    private fun service() = AudioEffectsService(
        dynamicsProcessingManager = mockk(relaxed = true),
        dspSettings = dspSettings,
        deviceProfileDao = dao,
        userPreferencesRepository = preferences,
    )

    private fun profile(
        isActive: Boolean = true,
        eqMode: String = AudioEffectsService.EQ_MODE_GRAPHIC,
        bassBoost: Int = 0,
        virtualizer: Int = 0,
        address: String = ADDRESS,
        crossfeed: String = CrossfeedPreset.OFF.key,
        outputGain: Int = AudioDspConfig.MAX_GAIN_PERCENT,
    ) = DeviceProfileEntity(
        name = "",
        deviceAddress = address,
        deviceType = "speaker",
        eqMode = eqMode,
        bassBoost = bassBoost,
        virtualizer = virtualizer,
        crossfeed = crossfeed,
        outputGain = outputGain,
        isActive = isActive,
    )

    private fun descriptor(type: UUID) = AudioEffect.Descriptor(
        type.toString(),
        UUID.randomUUID().toString(),
        AudioEffect.EFFECT_INSERT,
        type.toString(),
        "test",
    )

    private companion object {
        const val ADDRESS = AudioEffectsService.SPEAKER_ADDRESS
        const val SESSION_ID = 42
        const val HALF_STRENGTH = 500
        const val HALF_GAIN = 50
        const val QUARTER_GAIN = 25
        const val BUDS = "AA:BB:CC:DD:EE:FF"
    }
}

/**
 * Robolectric's `native_setup` is a no-op, so these shadows record the engines asked for and can refuse a build.
 * Two exist because `Equalizer` has its own shadow; a signature that misses the SDK's declaration is silently skipped.
 */
@Implements(value = AudioEffect::class, isInAndroidSdk = false)
open class ShadowCountingAudioEffect : ShadowAudioEffect() {

    @Suppress("LongParameterList", "UNUSED_PARAMETER")
    @Implementation
    protected fun native_setup(
        audioEffectThis: Any?,
        type: String?,
        uuid: String?,
        priority: Int,
        audioSession: Int,
        deviceType: Int,
        deviceAddress: String?,
        id: IntArray?,
        desc: Array<Any>?,
        extras: Parcel?,
        probe: Boolean,
    ): Int = BuiltEngines.record(type)

    /** The constructors read the strength answer as an int; a size mismatch surfaces as "set/get parameter error". */
    @Implementation
    override fun getDefaultParameter(parameter: ByteBuffer): Optional<ByteBuffer> =
        if (parameter.duplicate().order(ByteOrder.nativeOrder()).int == PARAM_STRENGTH_SUPPORTED) {
            Optional.of(parameterOf(Int.SIZE_BYTES) { putInt(1) })
        } else {
            Optional.empty()
        }

    protected companion object {
        const val PARAM_STRENGTH_SUPPORTED = 0
        const val PARAM_NUM_BANDS = 0
        const val PARAM_NUM_PRESETS = 7
        const val BAND_COUNT: Short = 5

        fun key(parameter: ByteBuffer): Int = parameter.duplicate().order(ByteOrder.nativeOrder()).int

        fun parameterOf(size: Int, write: ByteBuffer.() -> Unit): ByteBuffer {
            val parameter = ByteBuffer.allocate(size).order(ByteOrder.nativeOrder())
            parameter.write()
            parameter.rewind()
            return parameter.asReadOnlyBuffer()
        }
    }
}

@Implements(value = Equalizer::class, isInAndroidSdk = false)
class ShadowCountingEqualizer : ShadowCountingAudioEffect() {

    @Implementation
    override fun getDefaultParameter(parameter: ByteBuffer): Optional<ByteBuffer> = when (key(parameter)) {
        PARAM_NUM_BANDS -> Optional.of(parameterOf(Short.SIZE_BYTES) { putShort(BAND_COUNT) })
        PARAM_NUM_PRESETS -> Optional.of(parameterOf(Short.SIZE_BYTES) { putShort(0) })
        else -> Optional.empty()
    }
}

/** What the counting shadows share: which engines were asked for, and which one to refuse. */
object BuiltEngines {

    val built = mutableListOf<UUID>()
    var refused: UUID? = null

    fun record(type: String?): Int {
        val requested = UUID.fromString(type)
        built += requested
        return if (requested == refused) AudioEffect.ERROR_NO_INIT else AudioEffect.SUCCESS
    }

    fun reset() {
        built.clear()
        refused = null
    }
}
