package dev.loklifay.kitsu.service

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.util.Constants
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Dismissing playback outlives the screen it came from: a play still reading, an insertion waiting behind it
 * and a command waiting for the session all go with it, so the player never comes back on its own.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class QueueDismissTest {

    private val scheduler = TestCoroutineScheduler()
    private val browser = mockk<MediaBrowser>(relaxed = true)
    private val externalMedia = mockk<ExternalMediaResolver> {
        every { isAccessible(any()) } returns true
    }
    private val queues = mockk<QueueRepository>(relaxed = true) {
        every { observeActiveQueueId() } returns MutableStateFlow(QUEUE_ID)
        coEvery { activeQueueId() } returns QUEUE_ID
    }

    private var connected = true
    private val deferred = mutableListOf<PendingAction>()

    /** While set, reading rows by id waits for it: a slow database. */
    private var rowsGate: CompletableDeferred<Unit>? = null

    private val queue = PlaybackQueueController(
        scope = TestScope(UnconfinedTestDispatcher(scheduler)),
        ioDispatcher = StandardTestDispatcher(scheduler),
        queues = queues,
        sources = mockk<QueueSourceRepository>(relaxed = true),
        externalMedia = externalMedia,
        events = MutableSharedFlow(extraBufferCapacity = 8),
        controller = { browser.takeIf { connected } },
        deferUntilConnected = { deferred.add(it) },
        dropDeferred = {
            deferred.forEach { it.drop() }
            deferred.clear()
        },
        unknownArtist = { "Unknown artist" },
        isCasting = { false },
        tracksById = { ids ->
            rowsGate?.await()
            tracks(LIBRARY_SIZE).filter { it.id in ids }
        },
    )

    private fun tracks(count: Int) = (1..count).map {
        Track(
            id = it.toLong(),
            title = "Track $it",
            artist = "Artist",
            duration = 180_000L,
            filePath = "/music/track$it.mp3",
            fileName = "track$it.mp3",
            fileSize = 0L,
        )
    }

    @Test
    fun `a collection still loading when playback is dismissed never plays`() {
        val loaded = CompletableDeferred<List<Track>>()

        queue.playLoaded(PlaybackSource.Library) { loaded.await() }
        scheduler.runCurrent()
        queue.removals.dismiss()
        loaded.complete(tracks(2))
        scheduler.advanceUntilIdle()

        verify(exactly = 0) { browser.setMediaItems(any(), any(), any()) }
        verify(exactly = 0) { browser.play() }
        verify { browser.sendCustomCommand(match { it.customAction == Constants.CUSTOM_ACTION_DISMISS }, any()) }
    }

    @Test
    fun `shared files still being read when playback is dismissed do not fill the queue`() {
        every { externalMedia.takeReadPermission(any()) } returns Unit
        every { externalMedia.parseUri(any()) } answers {
            val uri = firstArg<Uri>()
            // The tail is read after the first file starts: the stop arrives meanwhile.
            if (uri.lastPathSegment != "1") queue.removals.dismiss()
            tracks(1).single().copy(id = -checkNotNull(uri.lastPathSegment).toLong(), filePath = uri.toString())
        }

        queue.playUris((1..3).map { Uri.parse("content://shared/$it") })
        scheduler.advanceUntilIdle()

        verify { browser.setMediaItems(any(), 0, 0L) }
        verify(exactly = 0) { browser.addMediaItems(any()) }
        verify(exactly = 0) { browser.addMediaItems(any(), any()) }
    }

    @Test
    fun `a play waiting for the session is dropped when playback is dismissed`() {
        connected = false

        queue.playIds(longArrayOf(1, 2), startIndex = 0)
        queue.removals.dismiss()
        connected = true
        deferred.toList().forEach { it.run() }
        scheduler.advanceUntilIdle()

        verify(exactly = 0) { browser.setMediaItems(any(), any(), any()) }
    }

    @Test
    fun `a track queued behind a play that is dismissed is not added, and learns it was not sent`() {
        rowsGate = CompletableDeferred()
        val sent = mutableListOf<Boolean>()

        queue.playIds(longArrayOf(1, 2), startIndex = 0)
        queue.insertions.addToQueue(tracks(LIBRARY_SIZE).subList(9, 10)) { sent += it }
        scheduler.runCurrent()
        queue.removals.dismiss()
        rowsGate?.complete(Unit)
        scheduler.advanceUntilIdle()

        verify(exactly = 0) { browser.addMediaItems(any()) }
        assertEquals(listOf(false), sent)
    }

    @Test
    fun `a track queued behind a play is not added to a queue cleared meanwhile`() {
        every { browser.mediaItemCount } returns 3
        every { browser.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId((firstArg<Int>() + 1).toString()).build()
        }
        rowsGate = CompletableDeferred()

        queue.playIds(longArrayOf(1, 2), startIndex = 0)
        queue.insertions.addToQueue(tracks(LIBRARY_SIZE).subList(9, 10))
        scheduler.runCurrent()
        queue.removals.clearQueue(positionMs = 0L)
        rowsGate?.complete(Unit)
        scheduler.advanceUntilIdle()

        verify(exactly = 0) { browser.addMediaItems(any()) }
    }

    @Test
    fun `a track queued behind a play is not added to the queue switched to meanwhile`() {
        rowsGate = CompletableDeferred()
        val sent = mutableListOf<Boolean>()

        queue.playIds(longArrayOf(1, 2), startIndex = 0)
        queue.insertions.addToQueue(tracks(LIBRARY_SIZE).subList(9, 10)) { sent += it }
        scheduler.runCurrent()
        queue.switchQueue(OTHER_QUEUE_ID)
        rowsGate?.complete(Unit)
        scheduler.advanceUntilIdle()

        verify(exactly = 0) { browser.addMediaItems(any()) }
        assertEquals(listOf(false), sent)
    }

    @Test
    fun `a collection still loading for the queue is not added to the queue switched to meanwhile`() {
        val loaded = CompletableDeferred<LongArray>()
        val queued = mutableListOf<Int>()

        queue.insertions.queueLoadedIds(next = false, PlaybackSource.Library, onQueued = queued::add) { loaded.await() }
        scheduler.runCurrent()
        queue.switchQueue(OTHER_QUEUE_ID)
        loaded.complete(longArrayOf(1, 2))
        scheduler.advanceUntilIdle()

        verify(exactly = 0) { browser.addMediaItems(any()) }
        assertEquals(emptyList<Int>(), queued)
    }

    @Test
    fun `a collection still loading for the queue is not added once playback is dismissed`() {
        val loaded = CompletableDeferred<List<Track>>()
        val queued = mutableListOf<Int>()

        queue.insertions.queueLoaded(next = false, PlaybackSource.Library, onQueued = queued::add) { loaded.await() }
        scheduler.runCurrent()
        queue.removals.dismiss()
        loaded.complete(tracks(2))
        scheduler.advanceUntilIdle()

        verify(exactly = 0) { browser.addMediaItems(any()) }
        assertEquals(emptyList<Int>(), queued)
    }

    private companion object {
        const val LIBRARY_SIZE = 20
        const val QUEUE_ID = 1L
        const val OTHER_QUEUE_ID = 2L
    }
}
