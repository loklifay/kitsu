@file:androidx.annotation.OptIn(UnstableApi::class)

package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.Context
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.QueueStateEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueuedTrack
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.cast.CastWindow
import dev.loklifay.kitsu.service.fromSource
import dev.loklifay.kitsu.service.playbackOrder
import dev.loklifay.kitsu.service.putMediaItems
import dev.loklifay.kitsu.service.session.QueueItems
import dev.loklifay.kitsu.service.session.SessionCommandCoordinator
import dev.loklifay.kitsu.service.sourcePosition
import dev.loklifay.kitsu.util.Constants
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class QueueUndoTest {

    private val scheduler = TestCoroutineScheduler()
    private val dispatcher = UnconfinedTestDispatcher(scheduler)
    private val scope = TestScope(dispatcher)

    private val rows = mutableMapOf<Long, List<QueueRow>>()
    private val states = mutableMapOf<Long, QueueStateEntity>()
    private var activeQueue = FIRST_QUEUE
    private val deletedIds = mutableSetOf<Long>()
    private val folders = mutableMapOf<Long, String>()

    /** Blocks reads of track rows while set. */
    private var rowsGate: CompletableDeferred<Unit>? = null

    private val queues = mockk<QueueRepository>(relaxed = true) {
        every { observeActiveQueueId() } returns emptyFlow()
        coEvery { activeQueueId() } answers { activeQueue }
        coEvery { setActiveQueueId(any()) } answers { activeQueue = firstArg() }
        coEvery { rowsOf(any()) } answers { rows[firstArg()].orEmpty() }
        coEvery { entriesOf(any()) } answers {
            rows[firstArg()].orEmpty()
                .map { QueuedTrack(track(it.trackId).toDomain(), it.sourcePosition, it.sourceGeneration) }
        }
        coEvery { saveRows(any(), any()) } answers { rows[firstArg()] = secondArg() }
        coEvery { stateOf(any()) } answers { states[firstArg()] }
        coEvery { saveState(any(), any(), any()) } answers {
            states[firstArg()] = QueueStateEntity(firstArg(), secondArg(), thirdArg())
        }
    }
    private val trackDao = mockk<TrackDao> {
        coEvery { getTrackMap(any()) } coAnswers {
            rowsGate?.await()
            (firstArg<Collection<Long>>().toSet() - deletedIds).associateWith(::track)
        }
    }
    private val castCoordinator = mockk<CastCoordinator> {
        every { isCasting } returns false
        every { sessionStarted } returns MutableSharedFlow()
        every { windowed(any(), any()) } answers { CastWindow(firstArg(), secondArg()) }
    }
    private val feeder = mockk<QueueSourceFeeder>(relaxed = true)

    private lateinit var exoPlayer: ExoPlayer
    private lateinit var host: PlaybackHost
    private lateinit var persistence: QueuePersistence
    private lateinit var undo: QueueUndo

    private fun attach() {
        exoPlayer = ExoPlayer.Builder(ApplicationProvider.getApplicationContext())
            .setLooper(Looper.getMainLooper())
            .build()
        host = PlaybackHost(
            exoPlayer,
            EndlessShufflePlayer(exoPlayer),
            exoPlayer,
            mockk<MediaLibrarySession>(relaxed = true),
        )
        persistence = QueuePersistence(
            queues = queues,
            scope = scope,
            ioDispatcher = dispatcher,
            context = ApplicationProvider.getApplicationContext<Context>(),
            writeScope = scope,
            castCoordinator = castCoordinator,
        )
        undo = QueueUndo(
            persistence = persistence,
            queues = queues,
            trackDao = trackDao,
            queueItems = QueueItems(mockk<Service>(relaxed = true), trackDao),
            feeder = feeder,
            castCoordinator = castCoordinator,
            scope = scope,
            ioDispatcher = dispatcher,
        )
        persistence.attach(host)
        undo.attach(host)
        settle()
    }

    @After
    fun tearDown() {
        persistence.detach()
        exoPlayer.release()
    }

    private fun settle() {
        scheduler.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()
        scheduler.advanceUntilIdle()
    }

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Kavinsky",
        duration = 180_000,
        filePath = "${folders[id] ?: "/music"}/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
    )

    private fun item(id: Long) = MediaItem.Builder().setMediaId("$id").setUri("/music/$id.mp3").build()

    private fun stored(vararg ids: Long) = ids.map { QueueRow(it) }

    private fun mediaIds() = (0 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it).mediaId }

    private fun entries(queueId: Long, vararg removed: Pair<Int, MediaItem>, shuffleOrder: IntArray? = null) =
        Bundle().apply {
            putLong(Constants.EXTRA_QUEUE_ID, queueId)
            putMediaItems(removed.map { it.second })
            putIntArray(Constants.EXTRA_TIMELINE_INDICES, removed.map { it.first }.toIntArray())
            putIntArray(Constants.EXTRA_SHUFFLE_ORDER, shuffleOrder)
        }

    private fun cleared(items: List<MediaItem>, currentIndex: Int, shuffleOrder: IntArray? = null) = Bundle().apply {
        putLong(Constants.EXTRA_QUEUE_ID, FIRST_QUEUE)
        putMediaItems(items)
        putInt(Constants.EXTRA_CURRENT_INDEX, currentIndex)
        putLong(Constants.EXTRA_POSITION_MS, 7_000L)
        putIntArray(Constants.EXTRA_SHUFFLE_ORDER, shuffleOrder)
    }

    @Test
    fun `entries go back to their own indices and the order that was playing comes back`() {
        rows[FIRST_QUEUE] = stored(1, 3, 5)
        attach()
        exoPlayer.shuffleModeEnabled = true

        undo.restoreEntries(entries(FIRST_QUEUE, 1 to item(2), 3 to item(4), shuffleOrder = intArrayOf(4, 1, 0, 3, 2)))
        settle()

        assertEquals(listOf("1", "2", "3", "4", "5"), mediaIds())
        assertEquals(listOf(4, 1, 0, 3, 2), playbackOrder(exoPlayer.currentTimeline, shuffled = true))
    }

    @Test
    fun `an entry whose track was deleted meanwhile stays out and the shuffle order closes up`() {
        rows[FIRST_QUEUE] = stored(1, 3, 5)
        attach()
        exoPlayer.shuffleModeEnabled = true
        deletedIds += 2L

        undo.restoreEntries(entries(FIRST_QUEUE, 1 to item(2), 3 to item(4), shuffleOrder = intArrayOf(4, 1, 0, 3, 2)))
        settle()

        assertEquals(listOf("1", "3", "4", "5"), mediaIds())
        assertEquals(listOf(3, 0, 2, 1), playbackOrder(exoPlayer.currentTimeline, shuffled = true))
    }

    @Test
    fun `an entry comes back with the path its file has now and its place in the long list`() {
        rows[FIRST_QUEUE] = stored(1)
        attach()
        folders[2] = "/music/renamed"
        val opened = MediaItem.Builder().setMediaId("-1").setUri("content://shared/1").build()

        undo.restoreEntries(entries(FIRST_QUEUE, 1 to item(2).fromSource(17, 42L), 2 to opened))
        settle()

        val back = exoPlayer.getMediaItemAt(1)
        assertTrue("${back.localConfiguration?.uri}", "renamed" in back.localConfiguration?.uri.toString())
        assertEquals(17, back.sourcePosition())
        assertEquals("content://shared/1", exoPlayer.getMediaItemAt(2).localConfiguration?.uri.toString())
    }

    @Test
    fun `entries of a queue switched away from go into its stored rows`() {
        activeQueue = SECOND_QUEUE
        rows[SECOND_QUEUE] = stored(9)
        rows[FIRST_QUEUE] = stored(1, 4)
        states[FIRST_QUEUE] = QueueStateEntity(FIRST_QUEUE, currentIndex = 1, positionMs = 5_000L)
        attach()
        deletedIds += 2L

        undo.restoreEntries(entries(FIRST_QUEUE, 1 to item(2), 2 to item(3)))
        settle()

        assertEquals(stored(1, 3, 4), rows[FIRST_QUEUE])
        assertEquals(QueueStateEntity(FIRST_QUEUE, currentIndex = 2, positionMs = 5_000L), states[FIRST_QUEUE])
        assertEquals(listOf("9"), mediaIds())
    }

    @Test
    fun `switching back to the queue while its entries are being restored finds them there`() {
        activeQueue = SECOND_QUEUE
        rows[SECOND_QUEUE] = stored(9)
        rows[FIRST_QUEUE] = stored(1, 3)
        attach()
        rowsGate = CompletableDeferred()

        undo.restoreEntries(entries(FIRST_QUEUE, 1 to item(2)))
        persistence.switchTo(FIRST_QUEUE)
        settle()
        checkNotNull(rowsGate).complete(Unit)
        settle()

        assertEquals(listOf("1", "2", "3"), mediaIds())
        assertEquals(stored(1, 2, 3), rows[FIRST_QUEUE])
    }

    @Test
    fun `an undo asked for before a switch does not land in the next queue`() {
        rows[FIRST_QUEUE] = stored(1, 3)
        rows[SECOND_QUEUE] = stored(9)
        attach()
        rowsGate = CompletableDeferred()

        undo.restoreEntries(entries(FIRST_QUEUE, 1 to item(2)))
        persistence.switchTo(SECOND_QUEUE)
        checkNotNull(rowsGate).complete(Unit)
        settle()

        assertEquals(listOf("9"), mediaIds())
        assertEquals(stored(1, 2, 3), rows[FIRST_QUEUE])
    }

    @Test
    fun `a queue played while an undo reads its rows is left alone`() {
        attach()
        rowsGate = CompletableDeferred()

        undo.restoreQueue(cleared(listOf(item(1), item(2)), currentIndex = 0))
        persistence.queueReplaced()
        exoPlayer.setMediaItem(item(9))
        checkNotNull(rowsGate).complete(Unit)
        settle()

        assertEquals(listOf("9"), mediaIds())
    }

    @Test
    fun `a dismissal while a cleared queue is being restored leaves the player empty`() {
        attach()
        rowsGate = CompletableDeferred()

        undo.restoreQueue(cleared(listOf(item(1), item(2)), currentIndex = 0))
        sessionCommands().handleCustomCommand(Constants.CUSTOM_ACTION_DISMISS, Bundle.EMPTY)
        checkNotNull(rowsGate).complete(Unit)
        settle()

        assertEquals(emptyList<String>(), mediaIds())
    }

    private fun sessionCommands() = SessionCommandCoordinator(
        service = mockk<Service>(relaxed = true),
        trackStatsDao = mockk(relaxed = true),
        castCoordinator = castCoordinator,
        userPreferencesRepository = mockk(relaxed = true),
        nowPlaying = mockk(relaxed = true),
        nowPlayingFavorite = mockk(relaxed = true) { every { current } returns MutableStateFlow(null) },
        telemetry = mockk(relaxed = true),
        queuePersistence = persistence,
        queueSourceFeeder = feeder,
        queueUndo = undo,
        headsetKeyMonitor = mockk(relaxed = true),
        inputEventLog = mockk(relaxed = true),
        activeAudioOutput = mockk(relaxed = true),
        crossfadeService = mockk(relaxed = true),
        scope = scope,
    ).also { it.attach(host) }

    @Test
    fun `a cleared queue comes back without deleted tracks, on the track that was playing`() {
        attach()
        deletedIds += 1L
        val items = listOf(item(1), item(2), item(3).fromSource(5, 42L))

        undo.restoreQueue(cleared(items, currentIndex = 2, shuffleOrder = intArrayOf(2, 0, 1)))
        settle()

        assertEquals(listOf("2", "3"), mediaIds())
        assertEquals(1, exoPlayer.currentMediaItemIndex)
        assertEquals(7_000L, exoPlayer.currentPosition)
        assertEquals(listOf(1, 0), playbackOrder(exoPlayer.currentTimeline, shuffled = true))
        verify { feeder.sourceChanged() }
    }

    @Test
    fun `clearing undone after a switch refills the cleared queue, not the playing one`() {
        activeQueue = SECOND_QUEUE
        rows[SECOND_QUEUE] = stored(9)
        attach()

        undo.restoreQueue(cleared(listOf(item(1), item(2), item(3)), currentIndex = 1))
        settle()

        assertEquals(stored(1, 2, 3), rows[FIRST_QUEUE])
        assertEquals(QueueStateEntity(FIRST_QUEUE, currentIndex = 1, positionMs = 7_000L), states[FIRST_QUEUE])
        assertEquals(listOf("9"), mediaIds())
    }

    private companion object {
        const val FIRST_QUEUE = 1L
        const val SECOND_QUEUE = 2L
    }
}
