package dev.loklifay.kitsu.service.playback

import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.exoplayer.ExoPlayer
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.service.ActiveOutputPolicy
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.OutputModeSettings
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * A mode takes effect on the track that is playing without touching the playback: the sinks follow the
 * setting at their next buffer, and offload is a preference Media3 applies by itself.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OutputModeControllerTest {

    private val scope = TestScope(StandardTestDispatcher())
    private val policy = MutableStateFlow(OutputPolicy())
    private val outputPolicy = mockk<ActiveOutputPolicy>()
    private val effects = mockk<AudioEffectsService>(relaxed = true)
    private val settings = OutputModeSettings()
    private val player = mockk<ExoPlayer>(relaxed = true)
    private var parameters = TrackSelectionParameters.DEFAULT

    @BeforeEach
    fun setUp() {
        every { outputPolicy.policy } returns policy
        every { player.trackSelectionParameters } answers { parameters }
        every { player.trackSelectionParameters = any() } answers { parameters = firstArg() }
        OutputModeController(outputPolicy, settings, effects, scope)
            .attach(PlaybackHost(player, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)))
        scope.testScheduler.runCurrent()
    }

    private fun switchTo(mode: OutputMode) {
        policy.value = OutputPolicy(mode = mode)
        scope.testScheduler.runCurrent()
    }

    @Test
    fun `going pure mid-track needs no seek`() {
        switchTo(OutputMode.PURE)

        assertEquals(OutputMode.PURE, settings.mode)
        verify(exactly = 0) { player.seekTo(any<Int>(), any()) }
        verify { effects.setProcessingAllowed(false) }
    }

    @Test
    fun `the battery mode asks for gapless offload`() {
        switchTo(OutputMode.BATTERY)

        val offload = parameters.audioOffloadPreferences
        assertEquals(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED, offload.audioOffloadMode)
        assertEquals(true, offload.isGaplessSupportRequired)
    }

    @Test
    fun `leaving the battery mode takes offload back`() {
        switchTo(OutputMode.BATTERY)

        switchTo(OutputMode.PROCESSING)

        assertEquals(AudioOffloadPreferences.DEFAULT, parameters.audioOffloadPreferences)
        verify { effects.setProcessingAllowed(true) }
    }
}
