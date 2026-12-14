package dev.loklifay.kitsu.service

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionCommand
import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.data.repository.StoredSourceList
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.util.Constants
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Filling the queue from a list: the tap waits for one file check, the rest arrives around the playing
 * track. The sweep marks missing files instead of removing them, so a vanished track stays visible.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlaybackQueueControllerTest {

    private val scheduler = TestCoroutineScheduler()
    private val scope = TestScope(UnconfinedTestDispatcher(scheduler))
    private val browser = mockk<MediaBrowser>(relaxed = true)
    private val externalMedia = mockk<ExternalMediaResolver>()
    private val queues = mockk<QueueRepository>(relaxed = true)
    private val sources = mockk<QueueSourceRepository>(relaxed = true)
    private val events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 8)

    private var connected = true
    private var casting = false
    private val deferred = mutableListOf<PendingAction>()
    private val activeQueue = MutableStateFlow(FIRST_QUEUE)

    /** While set, reading rows by id waits for it: a slow database. */
    private var rowsGate: CompletableDeferred<Unit>? = null

    init {
        every { queues.observeActiveQueueId() } returns activeQueue
        coEvery { queues.activeQueueId() } answers { activeQueue.value }
    }

    private val queue = PlaybackQueueController(
        scope = scope,
        ioDispatcher = StandardTestDispatcher(scheduler),
        queues = queues,
        sources = sources,
        externalMedia = externalMedia,
        events = events,
        controller = { browser.takeIf { connected } },
        deferUntilConnected = { deferred.add(it) },
        dropDeferred = {
            deferred.forEach { it.drop() }
            deferred.clear()
        },
        unknownArtist = { "Unknown artist" },
        isCasting = { casting },
        // Reversed, as rows read by id come back in no particular order.
        tracksById = { ids ->
            rowsGate?.await()
            tracks(LIBRARY_SIZE).filter { it.id in ids }.reversed()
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

    private fun List<MediaItem>.ids() = map { it.mediaId }

    @Test
    fun `a tap reads the file it is about to play, not the whole list`() {
        every { externalMedia.isAccessible(any()) } returns true

        queue.playTracks(tracks(3), startIndex = 1)
        scheduler.runCurrent()

        verify(exactly = 1) { externalMedia.isAccessible(any()) }
        val items = slot<List<MediaItem>>()
        verify { browser.setMediaItems(capture(items), 0, 0L) }
        assertEquals(listOf("2"), items.captured.ids())
        verify { browser.play() }
    }

    @Test
    fun `the rest of the list lands around the track that started`() {
        every { externalMedia.isAccessible(any()) } returns true

        queue.playTracks(tracks(5), startIndex = 2)
        scheduler.runCurrent()

        val after = slot<List<MediaItem>>()
        val before = slot<List<MediaItem>>()
        verify { browser.addMediaItems(capture(after)) }
        verify { browser.addMediaItems(0, capture(before)) }
        assertEquals(listOf("4", "5"), after.captured.ids())
        assertEquals(listOf("1", "2"), before.captured.ids())
    }

    @Test
    fun `a list past the direct limit is kept as the source list, with only the tapped track in the player`() {
        every { externalMedia.isAccessible(any()) } returns true
        val list = tracks(LONG_LIST)

        queue.playTracks(list, startIndex = 350)
        scheduler.runCurrent()

        val stored = slot<LongArray>()
        coVerify { sources.replaceSourceLists(any(), any(), capture(stored), any()) }
        assertEquals(list.map { it.id }, stored.captured.toList())
        val items = slot<List<MediaItem>>()
        verify { browser.setMediaItems(capture(items), 0, 0L) }
        assertEquals(listOf("351"), items.captured.ids())
        assertEquals(350, items.captured.single().sourcePosition())
        verify { browser.sendCustomCommand(match { it.customAction == Constants.CUSTOM_ACTION_QUEUE_SOURCE }, any()) }
        verify(exactly = 0) { browser.addMediaItems(any()) }
        verify(exactly = 0) { browser.addMediaItems(any(), any()) }
    }

    @Test
    fun `a long list held as ids reads only the row it starts on`() {
        every { externalMedia.isAccessible(any()) } returns true

        queue.playIds(LongArray(LONG_LIST) { it + 1L }, startIndex = 10)
        scheduler.runCurrent()

        val items = slot<List<MediaItem>>()
        verify { browser.setMediaItems(capture(items), 0, 0L) }
        assertEquals(listOf("11"), items.captured.ids())
        verify(exactly = 1) { externalMedia.isAccessible(any()) }
    }

    @Test
    fun `a short list held as ids plays in the order of the ids`() {
        every { externalMedia.isAccessible(any()) } returns true

        queue.playIds(longArrayOf(3, 1, 2), startIndex = 1)
        scheduler.runCurrent()

        val first = slot<List<MediaItem>>()
        val after = slot<List<MediaItem>>()
        val before = slot<List<MediaItem>>()
        verify { browser.setMediaItems(capture(first), 0, 0L) }
        verify { browser.addMediaItems(capture(after)) }
        verify { browser.addMediaItems(0, capture(before)) }
        assertEquals(listOf("1"), first.captured.ids())
        assertEquals(listOf("2"), after.captured.ids())
        assertEquals(listOf("3"), before.captured.ids())
    }

    @Test
    fun `a short list held as ids keeps a track listed twice, and starts on the entry tapped`() {
        every { externalMedia.isAccessible(any()) } returns true

        queue.playIds(longArrayOf(1, 2, 1), startIndex = 2)
        scheduler.runCurrent()

        val first = slot<List<MediaItem>>()
        val before = slot<List<MediaItem>>()
        verify { browser.setMediaItems(capture(first), 0, 0L) }
        verify { browser.addMediaItems(0, capture(before)) }
        assertEquals(listOf("1"), first.captured.ids())
        assertEquals(listOf("1", "2"), before.captured.ids())
        verify(exactly = 0) { browser.addMediaItems(any()) }
    }

    @Test
    fun `while casting the whole list goes to the receiver in one load`() {
        every { externalMedia.isAccessible(any()) } returns true
        casting = true

        queue.playTracks(tracks(4), startIndex = 2)
        scheduler.runCurrent()

        val items = slot<List<MediaItem>>()
        verify { browser.setMediaItems(capture(items), 2, 0L) }
        assertEquals(listOf("1", "2", "3", "4"), items.captured.ids())
        verify(exactly = 0) { browser.addMediaItems(any()) }
        verify(exactly = 0) { browser.addMediaItems(any(), any()) }
        verify { browser.play() }
    }

    @Test
    fun `the queue starts on the first readable track when the tapped one is gone`() {
        val list = tracks(3)
        every { externalMedia.isAccessible(any()) } returns true
        every { externalMedia.isAccessible(list[1]) } returns false

        queue.playTracks(list, startIndex = 1)
        scheduler.runCurrent()

        val items = slot<List<MediaItem>>()
        verify { browser.setMediaItems(capture(items), 0, 0L) }
        assertEquals(listOf("1"), items.captured.ids())
    }

    @Test
    fun `a file that vanished is marked rather than dropped`() {
        val list = tracks(3)
        every { externalMedia.isAccessible(any()) } returns true
        every { externalMedia.isAccessible(list[2]) } returns false
        val seen = mutableListOf<PlaybackEvent>()
        scope.launch { events.collect { seen.add(it) } }

        queue.playTracks(list, startIndex = 0)
        scheduler.runCurrent()
        assertTrue(queue.unavailableTrackIds.value.isEmpty())

        scheduler.advanceUntilIdle()

        assertEquals(setOf(3L), queue.unavailableTrackIds.value)
        verify(exactly = 0) { browser.removeMediaItems(any(), any()) }
        assertTrue(seen.any { it is PlaybackEvent.TrackUnavailable && it.track.id == 3L })
    }

    @Test
    fun `a file that came back stops being marked`() {
        val list = tracks(2)
        every { externalMedia.isAccessible(any()) } returns true
        every { externalMedia.isAccessible(list[1]) } returns false
        queue.playTracks(list, startIndex = 0)
        scheduler.advanceUntilIdle()
        assertEquals(setOf(2L), queue.unavailableTrackIds.value)

        every { externalMedia.isAccessible(any()) } returns true
        queue.playTracks(list, startIndex = 0)
        scheduler.advanceUntilIdle()

        assertTrue(queue.unavailableTrackIds.value.isEmpty())
    }

    @Test
    fun `a tap that arrives before the session is replayed, not dropped`() {
        every { externalMedia.isAccessible(any()) } returns true
        connected = false

        queue.playTracks(tracks(2), startIndex = 0)

        assertEquals(1, deferred.size)
        connected = true
        deferred.single().run()
        scheduler.runCurrent()

        verify { browser.setMediaItems(any(), 0, 0L) }
    }

    @Test
    fun `a track queued before the session is up lands after the play tapped before it, and is confirmed once sent`() {
        every { externalMedia.isAccessible(any()) } returns true
        connected = false
        rowsGate = CompletableDeferred()
        val sent = mutableListOf<Boolean>()

        queue.playIds(longArrayOf(1, 2), startIndex = 0)
        queue.insertions.addToQueue(tracks(LIBRARY_SIZE).subList(9, 10)) { sent += it }
        assertEquals(emptyList<Boolean>(), sent)
        connected = true
        deferred.forEach { it.run() }
        scheduler.runCurrent()
        rowsGate?.complete(Unit)
        scheduler.advanceUntilIdle()

        verifyOrder {
            browser.setMediaItems(any(), 0, 0L)
            browser.addMediaItems(match { it.ids() == listOf("10") })
        }
        assertEquals(listOf(true), sent)
    }

    @Test
    fun `a track queued for a session that never connects is not confirmed`() {
        connected = false
        val sent = mutableListOf<Boolean>()

        queue.insertions.playNext(tracks(1)) { sent += it }
        deferred.single().drop()

        assertEquals(listOf(false), sent)
        verify(exactly = 0) { browser.sendCustomCommand(any(), any()) }
    }

    @Test
    fun `a list played next goes over in one command, in its own order`() {
        every { externalMedia.isAccessible(any()) } returns true
        val sent = mutableListOf<Bundle>()
        every { browser.sendCustomCommand(any(), capture(sent)) } returns mockk(relaxed = true)

        queue.insertions.playNext(tracks(3))
        scheduler.runCurrent()

        assertEquals(listOf(listOf("1", "2", "3")), sent.map { it.playNextIds() })
    }

    @Test
    fun `an unreadable file in a list played next is reported and skipped`() {
        val list = tracks(3)
        every { externalMedia.isAccessible(any()) } returns true
        every { externalMedia.isAccessible(list[1]) } returns false
        val sent = mutableListOf<Bundle>()
        every { browser.sendCustomCommand(any(), capture(sent)) } returns mockk(relaxed = true)
        val seen = mutableListOf<PlaybackEvent>()
        scope.launch { events.collect { seen.add(it) } }

        queue.insertions.playNext(list)
        scheduler.runCurrent()

        assertEquals(listOf(listOf("1", "3")), sent.map { it.playNextIds() })
        assertTrue(seen.any { it is PlaybackEvent.TrackUnavailable && it.track.id == 2L })
    }

    @Test
    fun `a short collection played next by ids goes in the order of the ids`() {
        every { externalMedia.isAccessible(any()) } returns true
        val sent = mutableListOf<Bundle>()
        every { browser.sendCustomCommand(any(), capture(sent)) } returns mockk(relaxed = true)

        queue.insertions.queueLoadedIds(next = true, PlaybackSource.Library) { longArrayOf(3, 1, 2, 3) }
        scheduler.runCurrent()

        assertEquals(listOf(listOf("3", "1", "2", "3")), sent.map { it.playNextIds() })
    }

    @Test
    fun `a long collection played next or queued becomes another source list with its origin, its rows never read`() {
        val sent = mutableListOf<Bundle>()
        every { browser.sendCustomCommand(any(), capture(sent)) } returns mockk(relaxed = true)
        val ids = LongArray(LONG_LIST) { LONG_LIST - it.toLong() }

        queue.insertions.queueLoadedIds(next = true, PlaybackSource.genre("Rock")) { ids }
        queue.insertions.addToQueue(tracks(LONG_LIST), PlaybackSource.playlist(5L))
        scheduler.runCurrent()

        val stored = mutableListOf<LongArray>()
        val origins = mutableListOf<String>()
        coVerify(exactly = 2) { sources.addSourceList(any(), any(), capture(stored), capture(origins)) }
        assertEquals(
            listOf(PlaybackSource.genre("Rock"), PlaybackSource.playlist(5L)),
            origins.map(PlaybackSource::decode),
        )
        assertEquals(ids.toList(), stored[0].toList())
        assertEquals((1L..LONG_LIST).toList(), stored[1].toList())
        assertEquals(listOf(true, false), sent.map { it.getBoolean(Constants.EXTRA_PLAY_NEXT) })
        verify(exactly = 2) {
            browser.sendCustomCommand(match { it.customAction == Constants.CUSTOM_ACTION_ADD_QUEUE_SOURCE }, any())
        }
        verify(exactly = 0) { externalMedia.isAccessible(any()) }
        verify(exactly = 0) { browser.addMediaItems(any()) }
        coVerify(exactly = 0) { sources.replaceSourceLists(any(), any(), any(), any()) }
    }

    /** A browser holding [count] items with ids 1..count, playing the one at [current]. */
    private fun stubQueue(count: Int, current: Int, shuffle: Boolean = false) {
        every { browser.mediaItemCount } returns count
        every { browser.currentMediaItemIndex } returns current
        every { browser.shuffleModeEnabled } returns shuffle
        every { browser.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId((firstArg<Int>() + 1).toString()).build()
        }
    }

    @Test
    fun `neighbouring entries leave in one call per run, the last run first`() {
        stubQueue(count = 8, current = 7)

        queue.removals.removeEntries(listOf(0, 1, 2, 5, 6))

        verifyOrder {
            browser.removeMediaItems(5, 7)
            browser.removeMediaItems(0, 3)
        }
        verify(exactly = 2) { browser.removeMediaItems(any(), any()) }
    }

    @Test
    fun `the playing entry is never taken out`() {
        stubQueue(count = 3, current = 1)

        val removal = queue.removals.removeEntries(listOf(1))

        assertEquals(null, removal)
        verify(exactly = 0) { browser.removeMediaItems(any(), any()) }
    }

    @Test
    fun `undo hands the entries over with their queue, their indices and the order that was playing`() {
        stubQueue(count = 6, current = 5, shuffle = true)
        every { browser.currentTimeline } returns androidx.media3.common.Timeline.EMPTY
        val removal = checkNotNull(queue.removals.removeEntries(listOf(4, 1)))
        activeQueue.value = SECOND_QUEUE
        val sent = capturedCommands()

        queue.removals.restoreEntries(removal)

        val args = sent.single { (action) -> action == Constants.CUSTOM_ACTION_RESTORE_ENTRIES }.second
        assertEquals(FIRST_QUEUE, args.getLong(Constants.EXTRA_QUEUE_ID))
        assertEquals(listOf("2", "5"), args.mediaItems().ids())
        assertEquals(listOf(1, 4), args.getIntArray(Constants.EXTRA_TIMELINE_INDICES)?.toList())
        assertEquals((0..5).toList(), args.getIntArray(Constants.EXTRA_SHUFFLE_ORDER)?.toList())
    }

    @Test
    fun `an undo tapped while the session is gone waits for it`() {
        stubQueue(count = 3, current = 0)
        val removal = checkNotNull(queue.removals.removeEntries(listOf(2)))
        val sent = capturedCommands()
        connected = false

        queue.removals.restoreEntries(removal)
        connected = true
        deferred.single().run()

        assertEquals(listOf(Constants.CUSTOM_ACTION_RESTORE_ENTRIES), sent.map { it.first })
    }

    @Test
    fun `a slow read for an earlier tap never plays after a later one`() {
        every { externalMedia.isAccessible(any()) } returns true
        rowsGate = CompletableDeferred()

        queue.playIds(longArrayOf(1, 2), startIndex = 0)
        scheduler.runCurrent()
        queue.playTracks(tracks(LIBRARY_SIZE).subList(4, 6), startIndex = 0)
        scheduler.runCurrent()
        rowsGate?.complete(Unit)
        scheduler.advanceUntilIdle()

        val items = mutableListOf<List<MediaItem>>()
        verify { browser.setMediaItems(capture(items), 0, 0L) }
        assertEquals(listOf(listOf("5")), items.map { it.ids() })
    }

    @Test
    fun `a collection still loading for an earlier play never plays after a later tap`() {
        every { externalMedia.isAccessible(any()) } returns true
        val loaded = CompletableDeferred<List<Track>>()

        queue.playLoaded(PlaybackSource.Library) { loaded.await() }
        scheduler.runCurrent()
        queue.playTracks(tracks(LIBRARY_SIZE).subList(4, 6), startIndex = 0)
        scheduler.runCurrent()
        loaded.complete(tracks(2))
        scheduler.advanceUntilIdle()

        val items = mutableListOf<List<MediaItem>>()
        verify { browser.setMediaItems(capture(items), 0, 0L) }
        assertEquals(listOf(listOf("5")), items.map { it.ids() })
    }

    @Test
    fun `shuffling a collection before the session is up turns shuffle on before its first track`() {
        every { externalMedia.isAccessible(any()) } returns true
        connected = false

        queue.playLoadedIds(PlaybackSource.Library, shuffle = true) { longArrayOf(1, 2) }
        connected = true
        deferred.single().run()
        scheduler.advanceUntilIdle()

        verifyOrder {
            browser.shuffleModeEnabled = true
            browser.setMediaItems(any(), 0, 0L)
        }
    }

    @Test
    fun `a station started while a long list still loads keeps the long list out`() {
        every { externalMedia.isAccessible(any()) } returns true
        rowsGate = CompletableDeferred()

        queue.playIds(LongArray(LONG_LIST) { it + 1L }, startIndex = 0)
        scheduler.runCurrent()
        queue.playRadioStation(RadioStation(id = 1L, name = "Radio", url = "https://radio.example/stream"))
        rowsGate?.complete(Unit)
        scheduler.advanceUntilIdle()

        verify(exactly = 1) { browser.setMediaItems(any(), 0, 0L) }
        coVerify(exactly = 0) { sources.replaceSourceLists(any(), any(), any(), any()) }
    }

    @Test
    fun `switching queues drops what the leaving queue was still loading`() {
        every { externalMedia.isAccessible(any()) } returns true
        rowsGate = CompletableDeferred()

        queue.playIds(longArrayOf(1, 2), startIndex = 0)
        scheduler.runCurrent()
        queue.switchQueue(SECOND_QUEUE)
        rowsGate?.complete(Unit)
        scheduler.advanceUntilIdle()

        verify(exactly = 0) { browser.setMediaItems(any(), any(), any()) }
    }

    /** Their ids are made up, so a source list could never read the tail back. */
    @Test
    fun `shared files past the direct limit go to the player whole`() {
        every { externalMedia.isAccessible(any()) } returns true
        every { externalMedia.takeReadPermission(any()) } returns Unit
        every { externalMedia.parseUri(any()) } answers {
            val uri = firstArg<Uri>()
            tracks(1).single().copy(id = -checkNotNull(uri.lastPathSegment).toLong(), filePath = uri.toString())
        }
        val uris = (1..LONG_LIST).map { Uri.parse("content://shared/$it") }

        queue.playUris(uris, startIndex = 2)
        scheduler.advanceUntilIdle()

        val first = slot<List<MediaItem>>()
        val after = slot<List<MediaItem>>()
        val before = slot<List<MediaItem>>()
        verify { browser.setMediaItems(capture(first), 0, 0L) }
        verify { browser.addMediaItems(capture(after)) }
        verify { browser.addMediaItems(0, capture(before)) }
        assertEquals(listOf("-3"), first.captured.ids())
        assertEquals(LONG_LIST - 1, after.captured.size + before.captured.size)
        coVerify(exactly = 0) { sources.replaceSourceLists(any(), any(), any(), any()) }
    }

    @Test
    fun `undoing a clear leaves a play still reading in the queue switched to alone`() {
        every { externalMedia.isAccessible(any()) } returns true
        stubQueue(count = 3, current = 1)
        val snapshot = checkNotNull(queue.removals.clearQueue(positionMs = 7_000L))
        activeQueue.value = SECOND_QUEUE
        rowsGate = CompletableDeferred()
        queue.playIds(longArrayOf(5, 6), startIndex = 0)
        scheduler.runCurrent()

        queue.removals.restoreQueue(snapshot)
        scheduler.runCurrent()
        checkNotNull(rowsGate).complete(Unit)
        scheduler.advanceUntilIdle()

        val items = slot<List<MediaItem>>()
        verify { browser.setMediaItems(capture(items), 0, 0L) }
        assertEquals(listOf("5"), items.captured.ids())
    }

    @Test
    fun `a play in the playing queue leaves undoing a clear of a switched-away one to finish`() {
        every { externalMedia.isAccessible(any()) } returns true
        stubQueue(count = 3, current = 1)
        val listsGate = CompletableDeferred<Unit>()
        coEvery { sources.storedSourceListsOf(FIRST_QUEUE) } coAnswers {
            listsGate.await()
            emptyList()
        }
        val snapshot = checkNotNull(queue.removals.clearQueue(positionMs = 7_000L))
        activeQueue.value = SECOND_QUEUE
        val sent = capturedCommands()
        queue.removals.restoreQueue(snapshot)
        scheduler.runCurrent()

        queue.playTracks(tracks(LIBRARY_SIZE).subList(4, 6), startIndex = 0)
        scheduler.runCurrent()
        listsGate.complete(Unit)
        scheduler.advanceUntilIdle()

        val args = sent.single { (action) -> action == Constants.CUSTOM_ACTION_RESTORE_QUEUE }.second
        assertEquals(FIRST_QUEUE, args.getLong(Constants.EXTRA_QUEUE_ID))
    }

    @Test
    fun `undoing a clear hands over the timeline, the place and the shuffle order after the source lists`() {
        stubQueue(count = 3, current = 2, shuffle = true)
        every { browser.currentTimeline } returns androidx.media3.common.Timeline.EMPTY
        val list = StoredSourceList(9L, longArrayOf(1, 2, 3), seed = 4L, window = SourceWindow(0, 0), source = "")
        coEvery { sources.storedSourceListsOf(FIRST_QUEUE) } returns listOf(list)
        val snapshot = checkNotNull(queue.removals.clearQueue(positionMs = 7_000L))
        val sent = capturedCommands()

        queue.removals.restoreQueue(snapshot)
        scheduler.advanceUntilIdle()

        val (action, args) = sent.single()
        assertEquals(Constants.CUSTOM_ACTION_RESTORE_QUEUE, action)
        assertEquals(listOf("1", "2", "3"), args.mediaItems().ids())
        assertEquals(2, args.getInt(Constants.EXTRA_CURRENT_INDEX))
        assertEquals(7_000L, args.getLong(Constants.EXTRA_POSITION_MS))
        assertEquals(listOf(0, 1, 2), args.getIntArray(Constants.EXTRA_SHUFFLE_ORDER)?.toList())
        coVerify { sources.putStoredSourceList(FIRST_QUEUE, list) }
    }

    @Test
    fun `tracks queued one after another go out in tap order however long each takes`() {
        val list = tracks(2)
        every { externalMedia.isAccessible(any()) } returns true
        val slow = CompletableDeferred<List<Track>>()

        queue.insertions.queueLoaded(next = false, PlaybackSource.Library) { slow.await() }
        queue.insertions.addToQueue(list.subList(1, 2))
        scheduler.advanceUntilIdle()
        slow.complete(list.subList(0, 1))
        scheduler.advanceUntilIdle()

        val added = mutableListOf<List<MediaItem>>()
        verify { browser.addMediaItems(capture(added)) }
        assertEquals(listOf(listOf("1"), listOf("2")), added.map { it.ids() })
    }

    @Test
    fun `a play with nothing readable leaves the queue its source and its long lists`() {
        every { externalMedia.isAccessible(any()) } returns false

        queue.playTracks(tracks(1), source = PlaybackSource.playlist(5L))
        scheduler.advanceUntilIdle()
        queue.playIds(LongArray(LONG_LIST) { it + 1L }, source = PlaybackSource.playlist(6L))
        scheduler.advanceUntilIdle()

        verify(exactly = 0) { browser.setMediaItems(any(), any(), any()) }
        coVerify(exactly = 0) { sources.clearSourceLists(any()) }
        coVerify(exactly = 0) { queues.saveSource(any(), any()) }
        assertEquals(PlaybackSource.Library, queue.playbackSource.value)
    }

    @Test
    fun `an opened file leaves the stored queue its source and its long lists`() {
        every { externalMedia.takeReadPermission(any()) } returns Unit
        every { externalMedia.isAccessible(any()) } returns true
        every { externalMedia.parseUri(any()) } returns tracks(1).single().copy(id = -1L)

        queue.playUris(listOf(Uri.parse("content://shared/1")))
        scheduler.advanceUntilIdle()

        verify { browser.setMediaItems(any(), 0, 0L) }
        coVerify(exactly = 0) { sources.clearSourceLists(any()) }
        coVerify(exactly = 0) { queues.saveSource(any(), any()) }
    }

    @Test
    fun `a library list played after an opened file is stored as the source`() {
        every { externalMedia.isAccessible(any()) } returns true

        queue.playTracks(tracks(1), source = PlaybackSource.Library)
        scheduler.advanceUntilIdle()

        coVerify { queues.saveSource(FIRST_QUEUE, PlaybackSource.Library.encode()) }
        coVerify { sources.clearSourceLists(FIRST_QUEUE) }
    }

    /** Commands sent to the session from here on, with their arguments. */
    private fun capturedCommands(): List<Pair<String, Bundle>> {
        val sent = mutableListOf<Pair<String, Bundle>>()
        every { browser.sendCustomCommand(any(), any()) } answers {
            sent += firstArg<SessionCommand>().customAction to secondArg<Bundle>()
            mockk(relaxed = true)
        }
        return sent
    }

    private fun Bundle.playNextIds(): List<String> = mediaItems().ids()

    private companion object {
        const val LIBRARY_SIZE = 1000

        /** Past `SourceListHead.DIRECT_LIMIT`. */
        const val LONG_LIST = 700

        const val FIRST_QUEUE = 1L
        const val SECOND_QUEUE = 2L
    }
}
