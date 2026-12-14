package dev.loklifay.kitsu.domain.service

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaBrowser
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.service.PlaybackStateSync
import dev.loklifay.kitsu.util.ElapsedClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Extending the timer follows its unit, minutes or tracks. The clock is injected because the countdown
 * runs against a deadline: Doze throttles the coroutine, so subtracted ticks would drift.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SleepTimerExtendTest {

    private var now = 1_700_000_000_000L
    private val playbackState = MutableStateFlow(PlaybackState())
    private val playbackManager = mockk<PlaybackManager>(relaxed = true) {
        every { playbackState } returns this@SleepTimerExtendTest.playbackState
    }

    private val shakes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val shakeDetector = mockk<ShakeDetectorService>(relaxed = true) {
        every { shakeEvents } returns shakes
    }

    private fun service() = SleepTimerService(
        ApplicationProvider.getApplicationContext(),
        playbackManager,
        shakeDetector,
        ElapsedClock { now },
    )

    @Test
    fun `a track timer is extended by tracks, and minutes leave it alone`() {
        val timer = service()
        timer.startAfterTracks(3)

        timer.extendByTracks(2)
        assertEquals(5, timer.state.value.tracksRemaining)

        timer.extend(10)
        assertEquals(5, timer.state.value.tracksRemaining)
    }

    @Test
    fun `a countdown is extended by minutes, and tracks leave it alone`() {
        val timer = service()
        timer.startTimer(durationMinutes = 10)
        val afterStart = timer.state.value.remainingMs

        timer.extendByTracks(2)
        assertEquals(afterStart, timer.state.value.remainingMs)

        timer.extend(5)
        assertEquals(afterStart + 5 * 60_000L, timer.state.value.remainingMs)
    }

    /** Doze throttles the tick, so what is left must follow the clock, not the number of ticks. */
    @Test
    fun `the countdown follows the clock, not the number of ticks`() {
        val timer = service()
        timer.startTimer(durationMinutes = 10)

        now += 4 * 60_000L
        runTimerLoop()

        assertEquals(6 * 60_000L, timer.state.value.remainingMs)
    }

    /** Nothing else ever turns the volume back up, so a cancelled fade would stay quiet forever. */
    @Test
    fun `cancelling during a fade-out restores the volume`() {
        val timer = service()
        timer.startTimer(durationMinutes = 0, action = SleepTimerAction.FADE_OUT_PAUSE, fadeOutDurationSec = 10)
        runTimerLoop()
        assertTrue(timer.state.value.isFadingOut)

        timer.cancel()

        verify { playbackManager.setVolume(1f) }
    }

    @Test
    fun `a new timer right after a fade-out paused still restores the volume`() {
        val volumes = mutableListOf<Float>()
        every { playbackManager.setVolume(capture(volumes)) } returns Unit
        val timer = service()
        timer.startTimer(durationMinutes = 0, action = SleepTimerAction.FADE_OUT_PAUSE, fadeOutDurationSec = 1)
        runTimerLoop(Duration.ofMillis(1_300))
        verify { playbackManager.pause() }
        assertTrue(!timer.state.value.isActive)

        timer.startTimer(durationMinutes = 10)
        runTimerLoop()

        assertEquals(1f, volumes.last(), 0f)
    }

    /** The fade's own loop would otherwise pause at its end, minutes the user just added or not. */
    @Test
    fun `extending during a fade-out counts down again at full volume`() {
        val timer = service()
        timer.startTimer(durationMinutes = 0, action = SleepTimerAction.FADE_OUT_PAUSE, fadeOutDurationSec = 1)
        runTimerLoop(Duration.ofMillis(300))
        assertTrue(timer.state.value.isFadingOut)

        timer.extend(5)
        runTimerLoop()

        verify { playbackManager.setVolume(1f) }
        verify(exactly = 0) { playbackManager.pause() }
        assertTrue(timer.state.value.isActive && !timer.state.value.isFadingOut)
        assertEquals(5 * 60_000L, timer.state.value.remainingMs)
    }

    @Test
    fun `adding a track during a fade-out waits for that track`() {
        val timer = service()
        timer.startAfterTracks(1, action = SleepTimerAction.FADE_OUT_PAUSE, fadeOutDurationSec = 1)
        runTimerLoop()
        playbackState.value = PlaybackState(trackTransitions = 1)
        runTimerLoop(Duration.ofMillis(300))
        assertTrue(timer.state.value.isFadingOut)

        timer.extendByTracks(1)
        runTimerLoop()
        verify(exactly = 0) { playbackManager.pause() }

        playbackState.value = PlaybackState(trackTransitions = 2)
        runTimerLoop()
        verify { playbackManager.pause() }
    }

    /** Repeating one track never moves currentIndex, so the counter cannot watch that. */
    @Test
    fun `a repeated track still counts towards stop-after-N`() {
        val timer = service()
        timer.startAfterTracks(2)
        runTimerLoop()

        playbackState.value = PlaybackState(trackTransitions = 1)
        runTimerLoop()

        assertEquals(1, timer.state.value.tracksRemaining)
    }

    /** The last track's end starts no other track, yet it is a track heard to its end. */
    @Test
    fun `the queue running out counts towards stop-after-N`() {
        val timer = service()
        timer.startEndOfTrack()
        runTimerLoop()

        playbackState.value = PlaybackState(queueEnds = 1)
        runTimerLoop()

        assertTrue(!timer.state.value.isActive)
        verify { playbackManager.pause() }
    }

    /** The session's callbacks are folded into one posted sync, so a state can skip a count. */
    @Test
    fun `two tracks reported in one update both count`() {
        val timer = service()
        timer.startAfterTracks(2)
        runTimerLoop()

        playbackState.value = PlaybackState(trackTransitions = 2)
        runTimerLoop()

        assertTrue(!timer.state.value.isActive)
        verify { playbackManager.pause() }
    }

    @Test
    fun `losing and regaining the session counts no track`() {
        val listener = slot<Player.Listener>()
        val browser = mockk<MediaBrowser>(relaxed = true) {
            every { addListener(capture(listener)) } returns Unit
            every { currentMediaItem } returns null
            every { previousMediaItemIndex } returns C.INDEX_UNSET
            every { nextMediaItemIndex } returns C.INDEX_UNSET
        }
        val sync = PlaybackStateSync(
            TestScope(UnconfinedTestDispatcher()),
            { browser },
            MutableSharedFlow(),
            MutableStateFlow(null),
        )
        every { playbackManager.playbackState } returns sync.playbackState
        sync.onConnected()
        listener.captured.onMediaItemTransition(null, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        val timer = service()
        timer.startAfterTracks(2)
        runTimerLoop()

        sync.onDisconnected()
        runTimerLoop()
        sync.onConnected()
        runTimerLoop()

        assertEquals(2, timer.state.value.tracksRemaining)
    }

    @Test
    fun `a shake extends the running timer`() {
        val timer = service()
        timer.startTimer(durationMinutes = 10)
        runTimerLoop()

        shakes.tryEmit(Unit)
        runTimerLoop()

        assertEquals(15 * 60_000L, timer.state.value.remainingMs)
    }

    /** Starting the accelerometer on every tick and stopping it once would leave it on for good. */
    @Test
    fun `the accelerometer is held exactly as long as a timer runs`() {
        val timer = service()
        runTimerLoop()
        verify(exactly = 0) { shakeDetector.stopListening() }

        timer.startTimer(durationMinutes = 10)
        runTimerLoop()
        timer.cancel()
        runTimerLoop()

        verify(exactly = 1) { shakeDetector.startListening() }
        verify(exactly = 1) { shakeDetector.stopListening() }
    }

    /** Lets the service's own main-thread coroutines run without waiting out real seconds. */
    private fun runTimerLoop(duration: Duration = Duration.ofSeconds(2)) {
        shadowOf(Looper.getMainLooper()).idleFor(duration)
    }
}
