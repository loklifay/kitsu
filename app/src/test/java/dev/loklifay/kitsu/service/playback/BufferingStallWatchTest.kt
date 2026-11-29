package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.playback.dsp.AudioSinkProbe
import dev.loklifay.kitsu.util.KitsuLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * A local track that keeps buffering while it should play is a hang the sink cannot see (ExoPlayer
 * stops the renderers meanwhile), so the service logs it once, with the sink's state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BufferingStallWatchTest {

    private val scope = TestScope()
    private val warnings = mutableListOf<String>()
    private val listener = slot<Player.Listener>()
    private val player = mockk<ExoPlayer>(relaxed = true) {
        every { addListener(capture(listener)) } returns Unit
        every { playWhenReady } returns true
        every { currentMediaItem } returns MediaItem.Builder().setMediaId("7").build()
    }

    @BeforeEach
    fun setUp() = KitsuLog.installSink { _, _, _, message, _ -> warnings += message }

    @AfterEach
    fun tearDown() = KitsuLog.installSink { _, _, _, _, _ -> }

    private fun attach() = BufferingStallWatch(AudioSinkProbe(), scope).attach(
        PlaybackHost(
            exoPlayer = player,
            endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
            sessionPlayer = mockk<Player>(relaxed = true),
            session = mockk(relaxed = true),
        ),
    )

    private fun state(state: Int) {
        every { player.playbackState } returns state
        listener.captured.onPlaybackStateChanged(state)
    }

    @Test
    fun `five seconds of buffering while playing are logged once`() {
        every { player.playbackState } returns Player.STATE_BUFFERING
        attach()

        scope.advanceTimeBy(4_999L)
        scope.runCurrent()
        assertEquals(0, warnings.size)

        scope.advanceTimeBy(60_000L)
        assertEquals(1, warnings.size)
    }

    @Test
    fun `one stall is logged once however often play is pressed meanwhile`() {
        every { player.playbackState } returns Player.STATE_BUFFERING
        attach()
        scope.advanceTimeBy(6_000L)

        listener.captured.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        scope.advanceTimeBy(60_000L)
        assertEquals(1, warnings.size)

        state(Player.STATE_READY)
        state(Player.STATE_BUFFERING)
        scope.advanceTimeBy(60_000L)
        assertEquals(2, warnings.size)
    }

    @Test
    fun `buffering that ends in time is not logged`() {
        every { player.playbackState } returns Player.STATE_BUFFERING
        attach()

        scope.advanceTimeBy(3_000L)
        state(Player.STATE_READY)
        scope.advanceTimeBy(60_000L)

        assertEquals(0, warnings.size)
    }

    @Test
    fun `a radio stream may buffer as long as its network needs`() {
        every { player.currentMediaItem } returns MediaItem.Builder()
            .setMediaId("radio")
            .setMediaMetadata(MediaMetadata.Builder().setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION).build())
            .build()
        every { player.playbackState } returns Player.STATE_BUFFERING
        attach()

        scope.advanceTimeBy(60_000L)

        assertEquals(0, warnings.size)
    }
}
