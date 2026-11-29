package dev.loklifay.kitsu.domain.service

import app.cash.turbine.test
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Levelling, and so the background measurement, runs for the general setting or for any switched-on
 * output that overrides ReplayGain to on; switching that output's ReplayGain on starts it reactively.
 */
class OutputLevellingTest {

    private val preferences = mockk<UserPreferencesRepository>()
    private val deviceProfileDao = mockk<DeviceProfileDao>()

    private fun profile(replayGainMode: String, isActive: Boolean) = DeviceProfileEntity(
        name = "DAC",
        deviceAddress = AudioEffectsService.USB_ADDRESS,
        replayGainMode = replayGainMode,
        isActive = isActive,
    )

    @Test
    fun `the general setting alone decides when no output overrides it`() {
        assertFalse(levellingActive(ReplayGainMode.OFF, emptyList()))
        assertTrue(levellingActive(ReplayGainMode.TRACK, emptyList()))
    }

    @Test
    fun `only a switched-on output with a non-off override levels on its own`() {
        val album = profile(ReplayGainMode.ALBUM.key, isActive = true)

        assertTrue(levellingActive(ReplayGainMode.OFF, listOf(album)))
        assertFalse(levellingActive(ReplayGainMode.OFF, listOf(album.copy(isActive = false))))
        assertFalse(levellingActive(ReplayGainMode.OFF, listOf(album.copy(replayGainMode = ""))))
        assertFalse(levellingActive(ReplayGainMode.OFF, listOf(album.copy(replayGainMode = ReplayGainMode.OFF.key))))
    }

    @Test
    fun `active follows both the general mode and the profiles`() = runTest {
        val prefs = MutableStateFlow(PlaybackPreferences(replayGain = ReplayGainSettings(ReplayGainMode.OFF)))
        val profiles = MutableStateFlow(emptyList<DeviceProfileEntity>())
        every { preferences.playbackPreferences } returns prefs
        every { deviceProfileDao.getAllProfiles() } returns profiles

        OutputLevelling(preferences, deviceProfileDao).active.test {
            assertFalse(awaitItem())
            profiles.value = listOf(profile(ReplayGainMode.ALBUM.key, isActive = true))
            assertTrue(awaitItem())
            profiles.value = listOf(profile(ReplayGainMode.ALBUM.key, isActive = false))
            assertFalse(awaitItem())
            prefs.value = PlaybackPreferences(replayGain = ReplayGainSettings(ReplayGainMode.TRACK))
            assertTrue(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `isActive reads the current setting and profiles once`() = runTest {
        every { preferences.playbackPreferences } returns
            flowOf(PlaybackPreferences(replayGain = ReplayGainSettings(ReplayGainMode.OFF)))
        every { deviceProfileDao.getAllProfiles() } returns flowOf(emptyList())
        coEvery { deviceProfileDao.getAllProfilesList() } returns
            listOf(profile(ReplayGainMode.AUTO.key, isActive = true))

        assertTrue(OutputLevelling(preferences, deviceProfileDao).isActive())
    }
}
