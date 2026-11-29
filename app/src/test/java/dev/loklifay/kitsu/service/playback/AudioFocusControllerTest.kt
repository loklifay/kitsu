package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.Context
import android.media.AudioManager
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.BehaviorPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * A call must not leave the controller believing it still holds focus, or a play request during the
 * call would skip the focus request, which the system refuses while a call holds it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AudioFocusControllerTest {

    private val audioManager = RuntimeEnvironment.getApplication().getSystemService(AudioManager::class.java)
    private val service = mockk<Service>(relaxed = true) {
        every { getSystemService(Context.AUDIO_SERVICE) } returns audioManager
    }
    private val exoPlayer = mockk<ExoPlayer>(relaxed = true)
    private val sessionPlayer = mockk<Player>(relaxed = true)
    private val playerListener = slot<Player.Listener>()
    private val volume = PlaybackVolume()
    private val volumes = mutableListOf<Float>()

    @Before
    fun setUp() {
        every { sessionPlayer.addListener(capture(playerListener)) } returns Unit
        every { exoPlayer.playWhenReady } returns true
        every { exoPlayer.volume = capture(volumes) } just Runs
        volume.bind(exoPlayer)
    }

    private fun attach(prefs: BehaviorPreferences = BehaviorPreferences()): AudioFocusController {
        val preferences = mockk<UserPreferencesRepository> {
            every { behaviorPreferences } returns flowOf(prefs)
        }
        val controller = AudioFocusController(
            service = service,
            castCoordinator = mockk<CastCoordinator>(relaxed = true),
            userPreferencesRepository = preferences,
            volume = volume,
            scope = TestScope(UnconfinedTestDispatcher()),
        )
        controller.attach(
            PlaybackHost(
                exoPlayer = exoPlayer,
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = sessionPlayer,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        playerListener.captured.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        return controller
    }

    private fun focusChange(change: Int) =
        shadowOf(audioManager).lastAudioFocusRequest.listener.onAudioFocusChange(change)

    @Test
    fun `a play request during a call asks the system again`() {
        attach()
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        shadowOf(audioManager).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)

        playerListener.captured.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        verify(exactly = 2) { exoPlayer.pause() }
    }

    @Test
    fun `a call that lands while the track buffers still pauses it`() {
        every { exoPlayer.isPlaying } returns false
        attach()

        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)

        verify(exactly = 1) { exoPlayer.pause() }
    }

    @Test
    fun `the end of the call resumes playback`() {
        attach()

        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        focusChange(AudioManager.AUDIOFOCUS_GAIN)

        verify(exactly = 1) { exoPlayer.play() }
    }

    @Test
    fun `a player stopped during the call stays stopped`() {
        attach()
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        every { exoPlayer.playWhenReady } returns false

        playerListener.captured.onPlaybackStateChanged(Player.STATE_IDLE)
        focusChange(AudioManager.AUDIOFOCUS_GAIN)

        verify(exactly = 0) { exoPlayer.play() }
    }

    /** The resume arrives from the background, which only a service still in the foreground may do. */
    @Test
    fun `the service is held in the foreground only while a resume is coming`() {
        val controller = attach()

        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(controller.resumesAfterInterruption)

        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(controller.resumesAfterInterruption)
    }

    /** Paused by hand under a notification, the focus is let go, and no GAIN ever comes to lift the duck. */
    @Test
    fun `a pause during a duck brings the volume back`() {
        attach()
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(DUCKED, volumes.last(), 0f)

        every { exoPlayer.playWhenReady } returns false
        playerListener.captured.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        assertEquals(1f, volumes.last(), 0f)
    }

    @Test
    fun `waiting for the user after a call holds nothing`() {
        val controller = attach(BehaviorPreferences(resumeAfterInterruption = false))

        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(controller.resumesAfterInterruption)

        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        verify(exactly = 0) { exoPlayer.play() }
        assertNotNull(shadowOf(audioManager).lastAbandonedAudioFocusRequest)
    }

    private companion object {
        const val DUCKED = 0.2f
    }
}
