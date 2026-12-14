package dev.loklifay.kitsu.service.cast

import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The Cast SDK throws on the main thread for a queue message past 512 KiB, which a library queue
 * of about 700 tracks reaches. The receiver gets a first chunk, then one chunk per confirmed insert.
 */
@RunWith(RobolectricTestRunner::class)
class CastQueueFeederTest {

    private var receiverCount = 0
    private var receiverState = Player.STATE_IDLE
    private val remote = mockk<RemoteCastPlayer>(relaxed = true) {
        every { mediaItemCount } answers { receiverCount }
        every { playbackState } answers { receiverState }
    }
    private val feeder = CastQueueFeeder(remote)
    private val queue = (0 until 1_000).map { MediaItem.Builder().setMediaId("$it").build() }

    @Test
    fun `a short queue goes whole`() {
        val window = feeder.window(queue.take(150), startIndex = 40)

        assertEquals(150, window.items.size)
        assertEquals(40, window.startIndex)
    }

    @Test
    fun `a long queue goes as a window that keeps the playing track`() {
        val window = feeder.window(queue, startIndex = 600)

        assertEquals(CastQueueFeeder.WINDOW_SIZE, window.items.size)
        assertEquals("600", window.items[window.startIndex].mediaId)
    }

    @Test
    fun `nothing is added before the receiver has answered`() {
        feeder.window(queue, startIndex = 600)

        feeder.onEvents(remote, events())

        verify(exactly = 0) { remote.addMediaItems(any()) }
        verify(exactly = 0) { remote.addMediaItems(any(), any()) }
    }

    @Test
    fun `the rest follows one chunk per confirmed insert, the tail first`() {
        feeder.window(queue, startIndex = 600)
        receiverState = Player.STATE_READY
        receiverCount = CastQueueFeeder.WINDOW_SIZE

        feeder.onEvents(remote, events())
        feeder.onEvents(remote, events())
        verify(exactly = 1) { remote.addMediaItems(any()) }

        receiverCount += CastQueueFeeder.CHUNK_SIZE
        feeder.onEvents(remote, events())
        receiverCount += CastQueueFeeder.CHUNK_SIZE
        feeder.onEvents(remote, events())
        receiverCount += CastQueueFeeder.CHUNK_SIZE
        feeder.onEvents(remote, events())

        verifyOrder {
            remote.addMediaItems(queue.subList(750, 950))
            remote.addMediaItems(queue.subList(950, 1_000))
            remote.addMediaItems(0, queue.subList(400, 550))
            remote.addMediaItems(0, queue.subList(200, 400))
        }
    }

    @Test
    fun `a short addition goes whole`() {
        assertEquals(150, feeder.addition(queue.take(150)).size)
    }

    @Test
    fun `a long addition goes a chunk at a time, each right behind the one before`() {
        receiverState = Player.STATE_READY
        receiverCount = 10
        val added = queue.take(450)
        val onReceiver = (0 until 10).map { MediaItem.Builder().setMediaId("q$it").build() }.toMutableList()
        every { remote.getMediaItemAt(any()) } answers { onReceiver[firstArg()] }

        val first = feeder.addition(added)
        assertEquals(added.subList(0, 200), first)

        feeder.onEvents(remote, events())
        verify(exactly = 0) { remote.addMediaItems(any(), any()) }

        // The session put the first chunk after the receiver's third item, not at the end.
        onReceiver.addAll(3, first)
        receiverCount = onReceiver.size
        feeder.onEvents(remote, events())
        verify { remote.addMediaItems(203, added.subList(200, 400)) }

        onReceiver.addAll(203, added.subList(200, 400))
        receiverCount = onReceiver.size
        feeder.onEvents(remote, events())
        verify { remote.addMediaItems(403, added.subList(400, 450)) }
    }

    @Test
    fun `a chunk goes behind the last place the receiver holds the one before it`() {
        val added = queue.take(250)
        val onReceiver = mutableListOf<MediaItem>()
        stubReceiver(onReceiver)
        val first = feeder.addition(added)

        // The same run twice, then something else after the second.
        onReceiver += first + MediaItem.Builder().setMediaId("q").build() + first + MediaItem.Builder().build()
        receiverCount = onReceiver.size
        feeder.onEvents(remote, events())

        verify { remote.addMediaItems(401, added.subList(200, 250)) }
    }

    @Test
    fun `a chunk whose run the receiver no longer holds goes at the end`() {
        val added = queue.take(250)
        val onReceiver = mutableListOf<MediaItem>()
        stubReceiver(onReceiver)
        feeder.addition(added)

        // The first chunk was taken off the receiver before the next one went.
        onReceiver += (0 until 300).map { MediaItem.Builder().setMediaId("q$it").build() }
        receiverCount = onReceiver.size
        feeder.onEvents(remote, events())

        verify { remote.addMediaItems(added.subList(200, 250)) }
    }

    @Test
    fun `a chunk whose run ends the receiver's queue goes at the very end`() {
        val added = queue.take(250)
        val onReceiver = mutableListOf(MediaItem.Builder().setMediaId("q").build())
        stubReceiver(onReceiver)
        onReceiver += feeder.addition(added)
        receiverCount = onReceiver.size

        feeder.onEvents(remote, events())

        verify { remote.addMediaItems(201, added.subList(200, 250)) }
    }

    private fun stubReceiver(onReceiver: List<MediaItem>) {
        receiverState = Player.STATE_READY
        receiverCount = onReceiver.size
        every { remote.getMediaItemAt(any()) } answers { onReceiver[firstArg()] }
    }

    @Test
    fun `a new queue drops what an addition had left to send`() {
        receiverState = Player.STATE_READY
        receiverCount = 10
        feeder.addition(queue.take(450))

        feeder.window(queue.take(100), startIndex = 0)
        receiverCount = 100
        feeder.onEvents(remote, events())

        verify(exactly = 0) { remote.addMediaItems(any(), any()) }
        verify(exactly = 0) { remote.addMediaItems(any()) }
    }

    @Test
    fun `a queue taken back halfway is whole, with the playing track where it was`() {
        val window = feeder.window(queue, startIndex = 600)
        receiverState = Player.STATE_READY
        receiverCount = window.items.size
        feeder.onEvents(remote, events())

        val back = feeder.whole(window.items, window.startIndex)

        assertEquals(queue.map { it.mediaId }, back.items.map { it.mediaId })
        assertEquals("600", back.items[back.startIndex].mediaId)
    }

    @Test
    fun `a chunk that has landed is not laid twice`() {
        val window = feeder.window(queue, startIndex = 0)
        receiverState = Player.STATE_READY
        receiverCount = window.items.size
        feeder.onEvents(remote, events())

        val back = feeder.whole(queue.take(400), currentIndex = 3)

        assertEquals(queue.map { it.mediaId }, back.items.map { it.mediaId })
        assertEquals(3, back.startIndex)
    }

    @Test
    fun `a queue taken back before the receiver answered is the one it was asked to load`() {
        feeder.window(queue.take(150), startIndex = 40, positionMs = 90_000L)

        val back = feeder.whole(emptyList(), currentIndex = 0)

        assertEquals(150, back.items.size)
        assertEquals(40, back.startIndex)
        assertEquals(90_000L, back.positionMs)
    }

    @Test
    fun `a track removed while a chunk is in flight does not hold the rest back`() {
        feeder.window(queue, startIndex = 0)
        receiverState = Player.STATE_READY
        receiverCount = CastQueueFeeder.WINDOW_SIZE
        feeder.onEvents(remote, events())

        receiverCount -= 1
        feeder.onEvents(remote, events())
        receiverCount += CastQueueFeeder.CHUNK_SIZE
        feeder.onEvents(remote, events())

        verify { remote.addMediaItems(queue.subList(400, 600)) }
    }

    @Test
    fun `a queue cleared on the receiver gets nothing more of itself`() {
        feeder.window(queue, startIndex = 0)
        receiverState = Player.STATE_READY
        receiverCount = CastQueueFeeder.WINDOW_SIZE
        feeder.onEvents(remote, events())

        receiverCount = 0
        feeder.onEvents(remote, events())
        receiverCount = CastQueueFeeder.WINDOW_SIZE
        feeder.onEvents(remote, events())

        verify(exactly = 1) { remote.addMediaItems(any()) }
    }

    private fun events() = Player.Events(FlagSet.Builder().add(Player.EVENT_TIMELINE_CHANGED).build())
}
