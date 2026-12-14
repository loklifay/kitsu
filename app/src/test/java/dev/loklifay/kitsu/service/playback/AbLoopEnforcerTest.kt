package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.domain.service.trim.ReplacedFile
import dev.loklifay.kitsu.domain.service.trim.ReplacedFiles
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The loop is the service's: it holds with the screen gone, and it belongs to one track. */
@OptIn(ExperimentalCoroutinesApi::class)
class AbLoopEnforcerTest {

    private val scope = TestScope(StandardTestDispatcher())
    private val loop = AbLoop()
    private val replacedFiles = ReplacedFiles()
    private val listeners = mutableListOf<Player.Listener>()
    private var position = 0L
    private var playing: MediaItem = item(TRACK)
    private val player = mockk<Player>(relaxed = true) {
        every { addListener(capture(listeners)) } returns Unit
        every { isPlaying } returns true
        every { currentPosition } answers { position }
        every { duration } returns DURATION_MS
        every { playbackParameters } returns PlaybackParameters.DEFAULT
        every { currentMediaItem } answers { playing }
        every { seekTo(any<Long>()) } answers { position = firstArg() }
    }
    private val enforcer = AbLoopEnforcer(loop, replacedFiles, scope).also {
        it.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
    }

    @AfterEach
    fun tearDown() {
        enforcer.detach()
    }

    @Test
    fun `reaching B goes back to A and counts the loop`() {
        loop.update { AbRepeatState(TRACK, pointAMs = 10_000L, pointBMs = 20_000L, isActive = true) }
        position = 20_050L

        scope.testScheduler.advanceTimeBy(TICK_MS)
        scope.testScheduler.runCurrent()

        verify { player.seekTo(10_000L) }
        assertEquals(1, loop.state.value.loopCount)
    }

    @Test
    fun `a file opened from another app loops as well`() {
        playing = item(EXTERNAL)
        loop.update { AbRepeatState(EXTERNAL, pointAMs = 10_000L, pointBMs = 20_000L, isActive = true) }
        listeners.forEach { it.onMediaItemTransition(playing, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) }
        position = 20_050L

        scope.testScheduler.advanceTimeBy(TICK_MS)
        scope.testScheduler.runCurrent()

        verify { player.seekTo(10_000L) }
    }

    @Test
    fun `a loop up to the end of the track turns back before it`() {
        loop.update { AbRepeatState(TRACK, pointAMs = 10_000L, pointBMs = DURATION_MS, isActive = true) }
        position = DURATION_MS - 150L

        scope.testScheduler.advanceTimeBy(TICK_MS)
        scope.testScheduler.runCurrent()

        verify { player.seekTo(10_000L) }
    }

    @Test
    fun `another track ends the loop`() {
        loop.update { AbRepeatState(TRACK, pointAMs = 10_000L, pointBMs = 20_000L, isActive = true) }
        playing = item(OTHER)

        listeners.forEach { it.onMediaItemTransition(playing, Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) }
        position = 25_000L
        scope.testScheduler.advanceTimeBy(TICK_MS * 3)

        assertNull(loop.state.value.trackId)
        verify(exactly = 0) { player.seekTo(any<Long>()) }
    }

    @Test
    fun `repeating the same track keeps the loop`() {
        loop.update { AbRepeatState(TRACK, pointAMs = 10_000L, pointBMs = 20_000L, isActive = true) }

        listeners.forEach { it.onMediaItemTransition(playing, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) }

        assertEquals(TRACK, loop.state.value.trackId)
    }

    @Test
    fun `a rewritten file ends its loop`() {
        loop.update { AbRepeatState(TRACK, pointAMs = 10_000L, pointBMs = 20_000L, isActive = true) }
        scope.testScheduler.runCurrent()

        replacedFiles.announce(ReplacedFile(TRACK, mockk(relaxed = true)))
        scope.testScheduler.runCurrent()

        assertNull(loop.state.value.trackId)
    }

    private fun item(id: Long) = MediaItem.Builder().setMediaId(id.toString()).build()

    private companion object {
        const val TRACK = 7L
        const val OTHER = 8L
        const val EXTERNAL = -1L
        const val DURATION_MS = 180_000L
        const val TICK_MS = 100L
    }
}
