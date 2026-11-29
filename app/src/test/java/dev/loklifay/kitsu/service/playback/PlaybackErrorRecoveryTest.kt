package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * An unreadable file must not end the queue, since Media3 stops the player on the first source error.
 * Only I/O errors are stepped over: a decode failure is about the file and its message is shown.
 */
class PlaybackErrorRecoveryTest {

    private val player = mockk<Player>(relaxed = true)
    private val timeline = mockk<Timeline>(relaxed = true)
    private val listener = slot<Player.Listener>()

    private fun attach(): PlaybackErrorRecovery {
        every { player.addListener(capture(listener)) } returns Unit
        every { player.currentTimeline } returns timeline
        every { player.currentMediaItemIndex } returns 2
        every { player.repeatMode } returns Player.REPEAT_MODE_OFF
        every { player.shuffleModeEnabled } returns false
        every { timeline.getNextWindowIndex(any(), any(), any()) } returns 3

        val recovery = PlaybackErrorRecovery()
        recovery.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        return recovery
    }

    private fun error(code: Int) = PlaybackException("failed", null, code)

    @Test
    fun `a file that cannot be read is stepped over`() {
        attach()

        listener.captured.onPlayerError(error(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))

        verify { player.seekToDefaultPosition(3) }
        verify { player.prepare() }
    }

    /** A paused queue whose next file failed to load must not start playing by itself. */
    @Test
    fun `stepping over a file does not start a paused player`() {
        attach()

        listener.captured.onPlayerError(error(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))

        verify(exactly = 0) { player.play() }
    }

    @Test
    fun `a format the device cannot decode keeps its error`() {
        attach()

        listener.captured.onPlayerError(error(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))

        verify(exactly = 0) { player.seekToDefaultPosition(any<Int>()) }
    }

    @Test
    fun `the end of the queue is not stepped past`() {
        attach()
        every { timeline.getNextWindowIndex(any(), any(), any()) } returns C.INDEX_UNSET

        listener.captured.onPlayerError(error(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))

        verify(exactly = 0) { player.seekToDefaultPosition(any<Int>()) }
    }

    @Test
    fun `a run of failures gives up instead of spinning through the queue`() {
        attach()

        repeat(8) { listener.captured.onPlayerError(error(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)) }

        verify(exactly = 5) { player.seekToDefaultPosition(3) }
    }

    @Test
    fun `a track that plays again clears the run`() {
        attach()

        repeat(5) { listener.captured.onPlayerError(error(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)) }
        listener.captured.onIsPlayingChanged(true)
        listener.captured.onPlayerError(error(PlaybackException.ERROR_CODE_IO_UNSPECIFIED))

        verify(exactly = 6) { player.seekToDefaultPosition(3) }
    }

    /** Repeating one track would hand the same unreadable file back on every step. */
    @Test
    fun `repeat one is ignored when looking for the next track`() {
        attach()
        every { player.repeatMode } returns Player.REPEAT_MODE_ONE
        val repeatMode = slot<Int>()
        every { timeline.getNextWindowIndex(any(), capture(repeatMode), any()) } returns 3

        listener.captured.onPlayerError(error(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))

        assertEquals(Player.REPEAT_MODE_OFF, repeatMode.captured)
    }
}
