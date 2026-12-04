package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.service.ActiveOutputPolicy
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.CompletableFuture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The output decides who applies ReplayGain: the processors while it processes, nobody while it is
 * pure, and the player's volume while offload keeps every processor away from the stream.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReplayGainControllerTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val state = mockk<ReplayGainState>(relaxed = true)
    private val preferences = mockk<UserPreferencesRepository>()
    private val policy = MutableStateFlow(OutputPolicy())
    private val outputPolicy = mockk<ActiveOutputPolicy>()
    private val player = mockk<ExoPlayer>(relaxed = true)
    private val volume = PlaybackVolume().apply { bind(player) }
    private var appliedSettings = ReplayGainSettings()
    private val revision = MutableStateFlow(0)

    /** −6 dB, a factor of about 0.5. */
    private val tags = ReplayGainValues(trackGainDb = -6.0206f, trackPeak = 0.9f)

    @BeforeEach
    fun setUp() {
        val settings = ReplayGainSettings(mode = ReplayGainMode.TRACK)
        every { preferences.playbackPreferences } returns flowOf(PlaybackPreferences(replayGain = settings))
        every { outputPolicy.policy } returns policy
        every { state.settings = any() } answers { appliedSettings = firstArg() }
        every { state.settings } answers { appliedSettings }
        every { state.albumContext } returns emptySet()
        every { state.revision } returns revision
        every { state.request(any(), any()) } returns CompletableFuture.completedFuture(tags)
        every { state.await(any(), any()) } returns tags
        every { player.currentTimeline } returns SinglePeriodTimeline(
            1_000_000L,
            true,
            false,
            false,
            null,
            MediaItem.Builder().setMediaId("5").build(),
        )
        every { player.currentMediaItemIndex } returns 0
    }

    private fun attach(mode: OutputMode) {
        policy.value = OutputPolicy(mode = mode)
        ReplayGainController(state, preferences, outputPolicy, volume, scope, dispatcher)
            .attach(PlaybackHost(player, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)))
        scope.testScheduler.advanceUntilIdle()
    }

    @Test
    fun `a processing output leaves the gain to the processors`() {
        attach(OutputMode.PROCESSING)

        assertEquals(ReplayGainMode.TRACK, appliedSettings.mode)
        verify(exactly = 0) { player.volume = less(1f) }
    }

    @Test
    fun `a pure output applies no gain at all`() {
        attach(OutputMode.PURE)

        assertEquals(ReplayGainMode.OFF, appliedSettings.mode)
        verify(exactly = 0) { player.volume = less(1f) }
    }

    @Test
    fun `an offloaded output takes the gain through the volume`() {
        attach(OutputMode.BATTERY)

        assertEquals(ReplayGainMode.OFF, appliedSettings.mode)
        verify { player.volume = range(0.49f, 0.51f) }
    }

    @Test
    fun `the output's own mode wins over the settings`() {
        policy.value = OutputPolicy(mode = OutputMode.BATTERY, replayGainMode = ReplayGainMode.OFF)
        ReplayGainController(state, preferences, outputPolicy, volume, scope, dispatcher)
            .attach(PlaybackHost(player, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)))
        scope.testScheduler.advanceUntilIdle()

        verify(exactly = 0) { player.volume = less(1f) }
    }

    @Test
    fun `a new measurement of the playing track reaches an offloaded output's volume`() {
        attach(OutputMode.BATTERY)
        every { state.await(any(), any()) } returns ReplayGainValues(trackGainDb = -12.0412f, trackPeak = 0.9f)

        revision.value++
        scope.testScheduler.advanceUntilIdle()

        verify { player.volume = range(0.24f, 0.26f) }
    }
}
