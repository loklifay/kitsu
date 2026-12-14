package dev.loklifay.kitsu.service.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.local.entity.QueueStateEntity
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueuedTrack
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastWindow
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The queue that outlives the process: it restores only into a player nobody has filled yet, and
 * saves the position periodically because no player event announces it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class QueuePersistenceTest {

    private val scheduler = TestCoroutineScheduler()
    private val player = mockk<Player>(relaxed = true)
    private val queues = mockk<QueueRepository>(relaxed = true)
    private val listener = slot<Player.Listener>()
    private val activeQueue = MutableStateFlow(1L)

    private val stored = listOf(
        Track(
            id = 7,
            title = "Nightcall",
            artist = "Kavinsky",
            duration = 258_000L,
            filePath = "/music/nightcall.mp3",
            fileName = "nightcall.mp3",
            fileSize = 0L,
        ),
    )

    private fun onEmptyPlayer(body: suspend TestScope.() -> Unit) =
        runTest(UnconfinedTestDispatcher(scheduler), testBody = body)

    private fun attach(itemCounts: List<Int> = listOf(0)): QueuePersistence {
        coEvery { queues.activeQueueId() } returns 1L
        coEvery { queues.stateOf(1L) } returns QueueStateEntity(queueId = 1L, currentIndex = 0, positionMs = 42_000L)
        coEvery { queues.entriesOf(1L) } returns
            stored.map { QueuedTrack(it, sourcePosition = null, sourceGeneration = null) }
        every { player.addListener(capture(listener)) } returns Unit
        every { player.mediaItemCount } returnsMany itemCounts
        every { player.currentMediaItem } returns MediaItem.Builder().setMediaId("7").build()
        every { player.currentMediaItemIndex } returns 0
        every { player.currentPosition } returns 90_000L

        val scope = TestScope(UnconfinedTestDispatcher(scheduler))
        val persistence = QueuePersistence(
            queues = queues,
            scope = scope,
            ioDispatcher = StandardTestDispatcher(scheduler),
            context = ApplicationProvider.getApplicationContext<Context>(),
            writeScope = scope,
            castCoordinator = mockk {
                every { windowed(any(), any()) } answers { CastWindow(firstArg(), secondArg()) }
            },
        )
        persistence.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        scheduler.runCurrent()
        return persistence
    }

    @Test
    fun `the stored queue goes back where it stood`() {
        attach()

        verify { player.setMediaItems(any(), 0, 42_000L) }
    }

    @Test
    fun `a queue the user started while the rows were read is left alone`() {
        // The second answer is the player after a tap landed: the restore must not undo it.
        attach(itemCounts = listOf(0, 3, 3))

        verify(exactly = 0) { player.setMediaItems(any(), any(), any<Long>()) }
    }

    @Test
    fun `a queue the user started while the rows were read is written down`() {
        every { player.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId((firstArg<Int>() + 1).toString()).build()
        }

        attach(itemCounts = listOf(0, 3))
        scheduler.advanceUntilIdle()

        coVerify { queues.saveRows(1L, listOf(1L, 2L, 3L).map { QueueRow(it) }) }
        coVerify { queues.saveState(1L, 0, 90_000L) }
    }

    @Test
    fun `a queue already in the player on attach is written down`() {
        every { player.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId((firstArg<Int>() + 1).toString()).build()
        }

        attach(itemCounts = listOf(2))
        scheduler.advanceUntilIdle()

        coVerify { queues.saveRows(1L, listOf(1L, 2L).map { QueueRow(it) }) }
        coVerify(exactly = 0) { queues.entriesOf(any()) }
    }

    @Test
    fun `a playing track keeps writing its position down`() {
        attach()

        listener.captured.onIsPlayingChanged(true)
        scheduler.advanceTimeBy(61_000L)
        scheduler.runCurrent()

        coVerify(atLeast = 4) { queues.saveState(1L, 0, 90_000L) }
    }

    @Test
    fun `a paused track stops writing`() {
        attach()

        listener.captured.onIsPlayingChanged(false)
        scheduler.advanceTimeBy(60_000L)
        scheduler.runCurrent()

        coVerify(exactly = 1) { queues.saveState(1L, 0, 90_000L) }
    }

    @Test
    fun `a burst of queue changes is written once`() {
        attach()
        every { player.mediaItemCount } returns 2
        every { player.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId((firstArg<Int>() + 1).toString()).build()
        }
        val timeline = mockk<Timeline>(relaxed = true)

        repeat(3) { listener.captured.onTimelineChanged(timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }
        scheduler.advanceUntilIdle()

        coVerify(exactly = 1) { queues.saveRows(1L, listOf(QueueRow(1L), QueueRow(2L))) }
    }

    /** Every row is rewritten, so a change that moved no track (a trimmed end, a toggled heart) writes nothing. */
    @Test
    fun `a timeline change that moved no track is not written twice`() {
        attach()
        every { player.mediaItemCount } returns 2
        every { player.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId((firstArg<Int>() + 1).toString()).build()
        }
        val timeline = mockk<Timeline>(relaxed = true)

        repeat(2) {
            listener.captured.onTimelineChanged(timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            scheduler.advanceUntilIdle()
        }

        coVerify(exactly = 1) { queues.saveRows(1L, listOf(QueueRow(1L), QueueRow(2L))) }
    }

    @Test
    fun `an entry removed before the playing one writes its new place after the rows`() {
        attach()
        every { player.mediaItemCount } returns 3
        every { player.currentMediaItemIndex } returns 1
        every { player.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId((firstArg<Int>() + 1).toString()).build()
        }

        listener.captured.onTimelineChanged(mockk(relaxed = true), Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        scheduler.advanceUntilIdle()

        coVerifyOrder {
            queues.saveRows(1L, listOf(1L, 2L, 3L).map { QueueRow(it) })
            queues.saveState(1L, 1, 90_000L)
        }
    }

    @Test
    fun `after a full reset the next play is written under the queue that took over`() {
        every { queues.observeActiveQueueId() } returns activeQueue
        coEvery { queues.exists(any()) } returns true
        attach()
        every { player.mediaItemCount } returns 1
        every { player.getMediaItemAt(any()) } returns MediaItem.Builder().setMediaId("7").build()

        coEvery { queues.exists(1L) } returns false
        coEvery { queues.activeQueueId() } returns 2L
        activeQueue.value = 0L
        scheduler.advanceUntilIdle()

        coVerify { queues.saveRows(2L, listOf(QueueRow(7L))) }
        coVerify(exactly = 0) { queues.saveRows(1L, any()) }
    }

    @Test
    fun `the active id moving ahead of a switch does not move what the player holds`() {
        every { queues.observeActiveQueueId() } returns activeQueue
        coEvery { queues.exists(any()) } returns true
        attach()

        coEvery { queues.activeQueueId() } returns 2L
        activeQueue.value = 2L
        listener.captured.onIsPlayingChanged(false)
        scheduler.advanceUntilIdle()

        coVerify { queues.saveState(1L, 0, 90_000L) }
        coVerify(exactly = 0) { queues.saveState(2L, any(), any()) }
    }

    @Test
    fun `a change still waiting to be written goes to its own queue on a switch`() {
        val persistence = attach()
        every { player.mediaItemCount } returns 2
        every { player.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId((firstArg<Int>() + 1).toString()).build()
        }
        listener.captured.onTimelineChanged(mockk(relaxed = true), Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)

        persistence.switchTo(2L)
        scheduler.advanceUntilIdle()

        coVerify(exactly = 1) { queues.saveRows(1L, listOf(QueueRow(1L), QueueRow(2L))) }
        coVerify(exactly = 0) { queues.saveRows(2L, any()) }
    }

    @Test
    fun `switches in quick succession run one after another`() {
        val persistence = attach()
        coEvery { queues.stateOf(2L) } coAnswers {
            delay(1_000L)
            null
        }

        persistence.switchTo(2L)
        persistence.switchTo(3L)
        scheduler.advanceUntilIdle()

        coVerifyOrder {
            queues.setActiveQueueId(2L)
            queues.stateOf(2L)
            queues.saveState(2L, any(), any())
            queues.setActiveQueueId(3L)
        }
    }

    @Test
    fun `a queue set while a switch still reads its rows wins over the switch`() {
        val persistence = attach()
        coEvery { queues.stateOf(2L) } coAnswers {
            persistence.queueReplaced()
            null
        }

        persistence.switchTo(2L)
        scheduler.advanceUntilIdle()

        coVerify { queues.setActiveQueueId(2L) }
        // Only the restore's own load: the switch's arrived after a newer choice and was dropped.
        verify(exactly = 1) { player.setMediaItems(any(), any(), any<Long>()) }
    }

    @Test
    fun `switching away from a stream leaves the music queue's place as it was`() {
        val persistence = attach()
        val station = MediaItem.Builder().setMediaId("radio:1").build()
        every { player.currentMediaItem } returns station
        every { player.mediaItemCount } returns 1
        every { player.getMediaItemAt(0) } returns station

        persistence.switchTo(2L)
        scheduler.advanceUntilIdle()

        coVerify { queues.setActiveQueueId(2L) }
        coVerify(exactly = 0) { queues.saveState(1L, any(), any()) }
        coVerify(exactly = 0) { queues.saveRows(1L, any()) }
    }

    @Test
    fun `the place of a queue behind an opened file is counted among its library tracks`() {
        attach()
        val items = listOf("content://shared/x.mp3", "7", "8").map { MediaItem.Builder().setMediaId(it).build() }
        every { player.mediaItemCount } returns items.size
        every { player.getMediaItemAt(any()) } answers { items[firstArg()] }
        every { player.currentMediaItem } returns items[1]
        every { player.currentMediaItemIndex } returns 1

        listener.captured.onMediaItemTransition(items[1], Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
        scheduler.runCurrent()

        coVerify { queues.saveState(1L, 0, 90_000L) }
    }

    @Test
    fun `a seek is written down`() {
        attach()
        val position = mockk<Player.PositionInfo>(relaxed = true)

        listener.captured.onPositionDiscontinuity(position, position, Player.DISCONTINUITY_REASON_SEEK)
        scheduler.runCurrent()

        coVerify { queues.saveState(1L, 0, 90_000L) }
    }

    @Test
    fun `a play request on an empty player resumes the stored queue where it stood`() = onEmptyPlayer {
        val persistence = attach()
        coEvery { queues.entriesOf(1L) } returns listOf(7L, 8L, 9L).map {
            QueuedTrack(stored.first().copy(id = it), sourcePosition = null, sourceGeneration = null)
        }
        coEvery { queues.stateOf(1L) } returns QueueStateEntity(queueId = 1L, currentIndex = 2, positionMs = 42_000L)

        val resumed = persistence.storedQueue(wholeQueue = true)

        assertEquals(listOf("7", "8", "9"), resumed?.mediaItems?.map { it.mediaId })
        assertEquals(2, resumed?.startIndex)
        assertEquals(42_000L, resumed?.startPositionMs)
    }

    @Test
    fun `the resume card gets only the track that was playing`() = onEmptyPlayer {
        val persistence = attach()
        coEvery { queues.entriesOf(1L) } returns (stored + stored.map { it.copy(id = 8) })
            .map { QueuedTrack(it, sourcePosition = null, sourceGeneration = null) }
        coEvery { queues.stateOf(1L) } returns QueueStateEntity(queueId = 1L, currentIndex = 1, positionMs = 5_000L)

        val resumed = persistence.storedQueue(wholeQueue = false)

        assertEquals(listOf("8"), resumed?.mediaItems?.map { it.mediaId })
        assertEquals(0, resumed?.startIndex)
        assertEquals(5_000L, resumed?.startPositionMs)
    }

    @Test
    fun `there is nothing to resume without a stored queue`() = onEmptyPlayer {
        val persistence = attach()
        coEvery { queues.entriesOf(1L) } returns emptyList()

        assertNull(persistence.storedQueue(wholeQueue = true))
    }
}
