package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.dao.EqPresetDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.decodeBandLevels
import dev.loklifay.kitsu.domain.model.encodeBandLevels
import dev.loklifay.kitsu.domain.model.encodeParametricBands
import dev.loklifay.kitsu.domain.service.ActiveProfile
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.EqualizerManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EqualizerCustomPresetTest {

    private val dispatcher = StandardTestDispatcher()
    private val bands = encodeParametricBands(listOf(ParametricBand(frequencyHz = 1000, gainMb = 300)))
    private val stored = MutableStateFlow(
        DeviceProfileEntity(name = "", deviceAddress = AudioEffectsService.WIRED_ADDRESS, parametricBands = bands),
    )
    private var presetReads = 0
    private val presets = MutableStateFlow(emptyList<EqPresetEntity>())

    private val deviceProfileDao = mockk<DeviceProfileDao> {
        every { observeProfileByAddress(AudioEffectsService.WIRED_ADDRESS) } returns stored
        coEvery { getProfileByAddress(AudioEffectsService.WIRED_ADDRESS) } answers { stored.value }
        coEvery { update(any()) } answers { stored.value = firstArg() }
    }
    private val eqPresetDao = mockk<EqPresetDao>(relaxed = true) {
        every { observeAll() } returns flow {
            presetReads++
            presets.collect { emit(it) }
        }
        coEvery { getByName(any()) } answers { presets.value.firstOrNull { it.name == firstArg() } }
        coEvery { deleteByName(any()) } answers { presets.value = presets.value.filter { it.name != firstArg() } }
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a built-in preset turned custom keeps both of its curves`() = runTest(dispatcher) {
        val rock = checkNotNull(EqualizerManager.findPreset("Rock"))
        stored.value = stored.value.copy(eqPreset = rock.name)

        viewModel().selectPreset(AudioEffectsService.CUSTOM_PRESET)
        runCurrent()

        assertEquals(AudioEffectsService.CUSTOM_PRESET, stored.value.eqPreset)
        assertEquals(rock.bandLevels, decodeBandLevels(stored.value.customBandLevels))
        assertEquals(bands, stored.value.parametricBands)
    }

    @Test
    fun `an AutoEQ correction turned custom keeps its bands and loses its caption`() = runTest(dispatcher) {
        presets.value = listOf(preset("HD 600", source = EqPresetEntity.SOURCE_AUTOEQ))
        stored.value = stored.value.copy(eqMode = AudioEffectsService.EQ_MODE_PARAMETRIC, eqPreset = "HD 600")
        val equalizer = viewModel()
        backgroundScope.launch { equalizer.autoEqCorrection.collect {} }
        runCurrent()
        assertEquals(AutoEqCorrection("HD 600", modified = false), equalizer.autoEqCorrection.value)

        equalizer.selectPreset(AudioEffectsService.CUSTOM_PRESET)
        runCurrent()

        assertNull(equalizer.autoEqCorrection.value)
        assertEquals(bands, stored.value.parametricBands)
    }

    @Test
    fun `deleting the chosen preset leaves its curve as a custom one`() = runTest(dispatcher) {
        val levels = encodeBandLevels(List(EqualizerManager.BAND_COUNT) { 200 })
        presets.value = listOf(preset("Mine"))
        stored.value = stored.value.copy(eqPreset = "Mine", customBandLevels = levels)

        viewModel().deletePreset("Mine")
        runCurrent()

        assertEquals(AudioEffectsService.CUSTOM_PRESET, stored.value.eqPreset)
        assertEquals(levels, stored.value.customBandLevels)
    }

    @Test
    fun `the preset list and the AutoEQ caption read the presets once`() = runTest(dispatcher) {
        presets.value = listOf(preset("Mine"))
        val equalizer = viewModel()

        backgroundScope.launch { equalizer.autoEqCorrection.collect {} }
        backgroundScope.launch { equalizer.userPresetNames.collect {} }
        runCurrent()

        assertEquals(listOf("Mine"), equalizer.userPresetNames.value)
        assertEquals(1, presetReads)
    }

    private fun preset(name: String, source: String = EqPresetEntity.SOURCE_USER) = EqPresetEntity(
        name = name,
        bandLevels = encodeBandLevels(List(EqualizerManager.BAND_COUNT) { 0 }),
        parametricBands = bands,
        source = source,
    )

    private fun viewModel() = EqualizerViewModel(
        deviceProfileDao = deviceProfileDao,
        eqPresetDao = eqPresetDao,
        audioEffectsService = mockk(relaxed = true) {
            every { activeOutput } returns
                MutableStateFlow(ActiveProfile(AudioEffectsService.WIRED_ADDRESS, stored.value))
        },
        eqCurveFileService = mockk(relaxed = true),
        userPreferencesRepository = mockk(relaxed = true),
        profileSeed = mockk(relaxed = true),
        applicationScope = CoroutineScope(dispatcher),
        dynamicsProcessingManager = mockk(relaxed = true),
        savedStateHandle = SavedStateHandle(),
    )
}
