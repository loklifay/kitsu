package dev.loklifay.kitsu.service.cast

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * A receiver plays a cue track as its image from a start time and reports the image's clock; the
 * session has to see the track's, and every seek has to land inside the image where the track is.
 */
@RunWith(RobolectricTestRunner::class)
class ReceiverClippingPlayerTest {

    private val receiver = FakeReceiver(
        listOf(
            cueTrack("1", 0L, 286_000L),
            cueTrack("2", 286_000L, 563_400L),
            cueTrack("3", 563_400L, C.TIME_END_OF_SOURCE),
        ),
    )
    private var casting = true
    private val player = ReceiverClippingPlayer(receiver) { casting }

    @Test
    fun `a cue track on the receiver shows its own position and length`() {
        receiver.update(index = 1, positionMs = 300_000L)

        assertEquals(14_000L, player.currentPosition)
        assertEquals(277_400L, player.duration)
    }

    @Test
    fun `the last track of an image runs to the image's end`() {
        receiver.update(index = 2, positionMs = 600_000L)

        assertEquals(36_600L, player.currentPosition)
        assertEquals(IMAGE_MS - 563_400L, player.duration)
    }

    @Test
    fun `a seek inside a cue track lands at its place in the image`() {
        receiver.update(index = 1, positionMs = 300_000L)

        player.seekTo(30_000L)

        assertEquals(listOf(1 to 316_000L), receiver.seeks)
    }

    /** `RemoteCastPlayer` sends a default position as 0, and the receiver prefers it to the item's start time. */
    @Test
    fun `next starts the following track at its own start, not at the image's`() {
        receiver.update(index = 1, positionMs = 300_000L)

        player.seekToNextMediaItem()

        assertEquals(listOf(2 to 563_400L), receiver.seeks)
    }

    @Test
    fun `previous early in a cue track goes to the track before it`() {
        receiver.update(index = 2, positionMs = 564_400L)

        player.seekToPrevious()

        assertEquals(listOf(1 to 286_000L), receiver.seeks)
    }

    @Test
    fun `a queue loaded on the receiver starts the cue track where it begins`() {
        receiver.update(index = 0, positionMs = 0L)

        player.setMediaItems(receiver.items, 1, 5_000L)

        assertEquals(1 to 291_000L, receiver.loaded)
    }

    /** While the session moves between players, the local player's clipped window can still be the one reported. */
    @Test
    fun `a window that already starts at its clip is not moved again`() {
        receiver.update(index = 1, positionMs = 14_000L, clipApplied = true)

        player.seekTo(30_000L)

        assertEquals(14_000L, player.currentPosition)
        assertEquals(listOf(1 to 30_000L), receiver.seeks)
    }

    @Test
    fun `a receiver that plays past the track's end is moved to the next track`() {
        receiver.update(index = 0, positionMs = 0L)
        player.currentPosition

        receiver.update(index = 1, positionMs = 563_500L, playing = true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_500L))

        assertEquals(listOf(2 to 563_400L), receiver.seeks)
    }

    @Test
    fun `local playback passes through untouched`() {
        casting = false
        receiver.update(index = 1, positionMs = 300_000L)
        assertEquals(300_000L, player.currentPosition)
        assertEquals(IMAGE_MS, player.duration)

        player.seekToNextMediaItem()

        assertEquals(listOf(2 to C.TIME_UNSET), receiver.seeks)
    }

    private fun cueTrack(id: String, startMs: Long, endMs: Long) = MediaItem.Builder()
        .setMediaId(id)
        .setUri("file:///music/image.flac")
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(endMs).build(),
        )
        .build()

    /** Shapes its windows the way Media3's `CastTimeline` does: the whole image, the start only as default. */
    private class FakeReceiver(val items: List<MediaItem>) : SimpleBasePlayer(Looper.getMainLooper()) {

        private var index = 0
        private var positionMs = 0L
        private var playing = false
        private var clipApplied = false
        val seeks = mutableListOf<Pair<Int, Long>>()
        var loaded: Pair<Int, Long>? = null

        fun update(index: Int, positionMs: Long, playing: Boolean = false, clipApplied: Boolean = false) {
            this.index = index
            this.positionMs = positionMs
            this.playing = playing
            this.clipApplied = clipApplied
            invalidateState()
            shadowOf(Looper.getMainLooper()).idle()
        }

        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(items.mapIndexed(::window))
            .setCurrentMediaItemIndex(index)
            .setContentPositionMs(positionMs)
            .setPlaybackState(STATE_READY)
            .setPlayWhenReady(playing, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .build()

        private fun window(i: Int, item: MediaItem): MediaItemData {
            val clipping = item.clippingConfiguration
            val builder = MediaItemData.Builder(i).setMediaItem(item)
            if (clipApplied) {
                val endMs = if (clipping.endPositionMs == C.TIME_END_OF_SOURCE) IMAGE_MS else clipping.endPositionMs
                return builder
                    .setDurationUs((endMs - clipping.startPositionMs) * 1_000L)
                    .setPositionInFirstPeriodUs(clipping.startPositionUs)
                    .build()
            }
            return builder
                .setDurationUs(IMAGE_MS * 1_000L)
                .setDefaultPositionUs(clipping.startPositionUs)
                .build()
        }

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            seeks += mediaItemIndex to positionMs
            return Futures.immediateVoidFuture()
        }

        override fun handleSetMediaItems(
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<*> {
            loaded = startIndex to startPositionMs
            return Futures.immediateVoidFuture()
        }
    }

    private companion object {
        const val IMAGE_MS = 2_400_000L
    }
}
