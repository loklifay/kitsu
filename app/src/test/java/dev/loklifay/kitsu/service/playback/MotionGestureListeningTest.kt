package dev.loklifay.kitsu.service.playback

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.BehaviorPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.GestureAction
import dev.loklifay.kitsu.domain.service.FlipDetectorService
import dev.loklifay.kitsu.domain.service.ShakeDetectorService
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.InputEventLog
import dev.loklifay.kitsu.service.InputSource
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.session.SessionCommandCoordinator
import dev.loklifay.kitsu.util.WallClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The detectors are reference-counted singletons shared with the sleep timer, so an unpaired
 * `stopListening` would unregister the sensor under "shake to extend".
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MotionGestureListeningTest {

    private val shakes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val shakeDetector = mockk<ShakeDetectorService>(relaxed = true) {
        every { shakeEvents } returns shakes
    }
    private val flips = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    private val flipDetector = mockk<FlipDetectorService>(relaxed = true) {
        every { flipEvents } returns flips
    }
    private val player = mockk<Player>(relaxed = true) {
        every { playWhenReady } returns true
        every { isPlaying } returns true
    }
    private val sessionCommands = mockk<SessionCommandCoordinator>(relaxed = true)
    private val inputEvents = InputEventLog(WallClock { 0L })
    private val playerListener = slot<Player.Listener>()

    private fun attachController(prefs: BehaviorPreferences): MotionGestureController {
        every { player.addListener(capture(playerListener)) } returns Unit
        val preferences = mockk<UserPreferencesRepository> {
            every { behaviorPreferences } returns flowOf(prefs)
        }
        val controller = MotionGestureController(
            shakeDetectorService = shakeDetector,
            flipDetectorService = flipDetector,
            userPreferencesRepository = preferences,
            sessionCommands = sessionCommands,
            inputEvents = inputEvents,
            scope = TestScope(UnconfinedTestDispatcher()),
        )
        controller.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        return controller
    }

    @Test
    fun `a service that never listened releases nothing on teardown`() {
        val controller = attachController(
            BehaviorPreferences(shakeAction = GestureAction.NONE, flipAction = GestureAction.NONE),
        )

        controller.detach()

        verify(exactly = 0) { shakeDetector.stopListening() }
        verify(exactly = 0) { flipDetector.stopListening() }
    }

    @Test
    fun `every start is matched by exactly one stop`() {
        val controller = attachController(
            BehaviorPreferences(shakeAction = GestureAction.NEXT, flipAction = GestureAction.PAUSE),
        )

        verify(exactly = 1) { shakeDetector.startListening() }
        verify(exactly = 1) { flipDetector.startListening() }

        controller.detach()

        verify(exactly = 1) { shakeDetector.stopListening() }
        verify(exactly = 1) { flipDetector.stopListening() }
    }

    @Test
    fun `the two gestures are counted separately`() {
        val controller = attachController(
            BehaviorPreferences(shakeAction = GestureAction.NEXT, flipAction = GestureAction.NONE),
        )

        controller.detach()

        verify(exactly = 1) { shakeDetector.stopListening() }
        verify(exactly = 0) { flipDetector.stopListening() }
    }

    @Test
    fun `detaching twice does not release twice`() {
        val controller = attachController(
            BehaviorPreferences(shakeAction = GestureAction.NEXT, flipAction = GestureAction.PAUSE),
        )

        controller.detach()
        controller.detach()

        verify(exactly = 1) { shakeDetector.stopListening() }
        verify(exactly = 1) { flipDetector.stopListening() }
    }

    @Test
    fun `the accelerometer is released while playback is paused`() {
        attachController(BehaviorPreferences(shakeAction = GestureAction.NEXT, flipAction = GestureAction.PAUSE))

        every { player.playWhenReady } returns false
        playerListener.captured.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        verify(exactly = 1) { shakeDetector.stopListening() }
        verify(exactly = 0) { flipDetector.stopListening() }
    }

    @Test
    fun `turning the phone back over resumes the pause the flip made`() {
        attachController(BehaviorPreferences(flipAction = GestureAction.PAUSE))

        flips.tryEmit(true)
        flips.tryEmit(false)

        verify(exactly = 1) { player.pause() }
        verify(exactly = 1) { player.play() }
    }

    @Test
    fun `turning the phone back over leaves a pause the user made`() {
        every { player.playWhenReady } returns false
        attachController(BehaviorPreferences(flipAction = GestureAction.PAUSE))

        flips.tryEmit(true)
        flips.tryEmit(false)

        verify(exactly = 0) { player.pause() }
        verify(exactly = 0) { player.play() }
    }

    @Test
    fun `a shake does the action chosen for it`() {
        attachController(BehaviorPreferences(shakeAction = GestureAction.PREVIOUS))

        shakes.tryEmit(Unit)

        verify(exactly = 1) { sessionCommands.perform(GestureAction.PREVIOUS) }
        verify(exactly = 0) { sessionCommands.perform(GestureAction.NEXT) }
    }

    @Test
    fun `a flip that skips does not resume anything when turned back`() {
        attachController(BehaviorPreferences(flipAction = GestureAction.NEXT))

        flips.tryEmit(true)
        flips.tryEmit(false)

        verify(exactly = 1) { sessionCommands.perform(GestureAction.NEXT) }
        verify(exactly = 0) { player.pause() }
        verify(exactly = 0) { player.play() }
    }

    @Test
    fun `a flip is named as the cause of the play it makes`() {
        attachController(BehaviorPreferences(flipAction = GestureAction.PAUSE))

        flips.tryEmit(true)
        flips.tryEmit(false)

        val cause = inputEvents.lastCause()
        assertEquals(InputSource.SENSOR, cause?.source)
        assertEquals("FACE_UP", cause?.name)
    }
}
