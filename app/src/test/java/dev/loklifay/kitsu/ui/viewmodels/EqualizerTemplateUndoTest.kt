package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.service.ActiveProfile
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.OutputTemplate
import dev.loklifay.kitsu.domain.service.normalized
import dev.loklifay.kitsu.domain.service.withTemplate
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** A template's undo toast outlives the equalizer screen, so putting the profile back must not need it. */
@OptIn(ExperimentalCoroutinesApi::class)
class EqualizerTemplateUndoTest {

    private val dispatcher = StandardTestDispatcher()
    private val profile = DeviceProfileEntity(name = "", deviceAddress = AudioEffectsService.WIRED_ADDRESS)
    private val written = mutableListOf<DeviceProfileEntity>()
    private val deviceProfileDao = mockk<DeviceProfileDao>(relaxed = true) {
        every { observeProfileByAddress(AudioEffectsService.WIRED_ADDRESS) } returns flowOf(profile)
        coEvery { getProfileByAddress(AudioEffectsService.WIRED_ADDRESS) } answers { written.lastOrNull() ?: profile }
        coEvery { update(capture(written)) } returns Unit
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(applicationScope: CoroutineScope) = EqualizerViewModel(
        deviceProfileDao = deviceProfileDao,
        eqPresetDao = mockk(relaxed = true) { every { observeAll() } returns flowOf(emptyList()) },
        audioEffectsService = mockk(relaxed = true) {
            every { activeOutput } returns MutableStateFlow(ActiveProfile(AudioEffectsService.WIRED_ADDRESS, profile))
        },
        eqCurveFileService = mockk(relaxed = true),
        userPreferencesRepository = mockk(relaxed = true),
        profileSeed = mockk(relaxed = true),
        applicationScope = applicationScope,
        dynamicsProcessingManager = mockk(relaxed = true),
        savedStateHandle = SavedStateHandle(),
    )

    @Test
    fun `an undo after leaving the screen puts the profile back as it was`() = runTest(dispatcher) {
        val equalizer = viewModel(backgroundScope)
        var undo: (() -> Unit)? = null

        equalizer.applyTemplate(OutputTemplate.CAR) { undo = it }
        testScheduler.runCurrent()
        equalizer.viewModelScope.cancel()
        checkNotNull(undo).invoke()
        testScheduler.runCurrent()

        assertEquals(listOf(profile.withTemplate(OutputTemplate.CAR).normalized(), profile), written)
    }
}
