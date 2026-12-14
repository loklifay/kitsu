package dev.loklifay.kitsu.service.playback

import androidx.media3.exoplayer.ExoPlayer
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.service.ActiveOutputPolicy
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.EnergySavingManager
import dev.loklifay.kitsu.domain.service.SleepTimerMode
import dev.loklifay.kitsu.domain.service.SleepTimerService
import dev.loklifay.kitsu.domain.service.SleepTimerState
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackSettingsBinderTest {

    private val applied = mutableListOf<CrossfadeSettings>()
    private val timer = MutableStateFlow(SleepTimerState())
    private val loop = AbLoop()

    @BeforeEach
    fun setUp() = PlaybackSettingsBinder(
        userPreferencesRepository = mockk<UserPreferencesRepository> {
            every { playbackPreferences } returns flowOf(PlaybackPreferences(crossfadeDuration = 6))
        },
        crossfadeService = mockk<CrossfadeService> { every { configure(capture(applied), any()) } returns Unit },
        energySavingManager = mockk<EnergySavingManager> {
            every { effectivePerformancePreferences } returns emptyFlow()
        },
        outputPolicy = mockk<ActiveOutputPolicy> { every { policy } returns MutableStateFlow(OutputPolicy()) },
        dspSettings = AudioDspSettings(),
        sleepTimer = mockk<SleepTimerService> { every { state } returns timer },
        abLoop = loop,
        scope = TestScope(UnconfinedTestDispatcher()),
    ).attach(
        PlaybackHost(
            mockk<ExoPlayer>(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
        ),
    )

    @Test
    fun `the last track before the sleep timer stops is not crossfaded`() {
        timer.value = SleepTimerState(isActive = true, mode = SleepTimerMode.AFTER_TRACKS, tracksRemaining = 2)
        assertTrue(applied.last().enabled)

        timer.value = timer.value.copy(tracksRemaining = 1)
        assertFalse(applied.last().enabled)

        timer.value = SleepTimerState()
        assertTrue(applied.last().enabled)
    }

    @Test
    fun `a looped track is not crossfaded`() {
        loop.update { AbRepeatState(trackId = 1L, pointAMs = 0L, pointBMs = 5_000L, isActive = true) }
        assertFalse(applied.last().enabled)

        loop.clear()
        assertTrue(applied.last().enabled)
    }
}
