package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.dao.EqPresetDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.decodeBandLevels
import dev.loklifay.kitsu.domain.model.decodeParametricBands
import dev.loklifay.kitsu.domain.model.encodeBandLevels
import dev.loklifay.kitsu.domain.model.encodeParametricBands
import dev.loklifay.kitsu.domain.service.ActiveProfile
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** A preset stored before imports were checked can hold any number; choosing it must not put that on the profile. */
@OptIn(ExperimentalCoroutinesApi::class)
class EqualizerPresetRangeTest {

    private val dispatcher = StandardTestDispatcher()
    private val profile = DeviceProfileEntity(name = "", deviceAddress = AudioEffectsService.WIRED_ADDRESS)
    private val written = slot<DeviceProfileEntity>()

    private val deviceProfileDao = mockk<DeviceProfileDao>(relaxed = true) {
        every { observeProfileByAddress(AudioEffectsService.WIRED_ADDRESS) } returns flowOf(profile)
        coEvery { getProfileByAddress(AudioEffectsService.WIRED_ADDRESS) } returns profile
        coEvery { update(capture(written)) } returns Unit
    }
    private val eqPresetDao = mockk<EqPresetDao>(relaxed = true) {
        every { observeAll() } returns flowOf(emptyList())
        coEvery { getByName(PRESET) } returns EqPresetEntity(
            name = PRESET,
            bandLevels = encodeBandLevels(List(BANDS) { LOUD_MB }),
            parametricBands = encodeParametricBands(listOf(ParametricBand(frequencyHz = 1000, gainMb = LOUD_MB))),
        )
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a saved preset with out-of-range levels lands on the profile within range`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.selectPreset(PRESET)
        advanceUntilIdle()

        assertEquals(List(BANDS) { ParametricBand.MAX_GAIN_MB }, decodeBandLevels(written.captured.customBandLevels))
        assertEquals(
            listOf(ParametricBand.MAX_GAIN_MB),
            decodeParametricBands(written.captured.parametricBands).map { it.gainMb },
        )
    }

    private fun viewModel() = EqualizerViewModel(
        deviceProfileDao = deviceProfileDao,
        eqPresetDao = eqPresetDao,
        audioEffectsService = mockk(relaxed = true) {
            every { activeOutput } returns MutableStateFlow(ActiveProfile(AudioEffectsService.WIRED_ADDRESS, profile))
        },
        eqCurveFileService = mockk(relaxed = true),
        userPreferencesRepository = mockk(relaxed = true),
        profileSeed = mockk(relaxed = true),
        applicationScope = CoroutineScope(dispatcher),
        dynamicsProcessingManager = mockk(relaxed = true),
        savedStateHandle = SavedStateHandle(),
    )

    private companion object {
        const val PRESET = "Old import"
        const val BANDS = 10
        const val LOUD_MB = 9000
    }
}
