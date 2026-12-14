@file:androidx.annotation.OptIn(UnstableApi::class)

package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.data.repository.SourceList
import dev.loklifay.kitsu.domain.model.QueueSequence
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.fromSource
import dev.loklifay.kitsu.service.playbackOrder
import dev.loklifay.kitsu.service.session.QueueItems
import dev.loklifay.kitsu.service.sourceGeneration
import dev.loklifay.kitsu.service.sourcePosition
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * A long queue on a real player: the window grows around the tapped track and follows the shuffle
 * switch; a long list put next or queued becomes a source of its own.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class QueueSourceFeederTest {

    private val listIds = LongArray(LIST_SIZE) { it + 1L }
    private val otherIds = LongArray(LIST_SIZE) { OTHER_FIRST_ID + it }
    private val lists = mutableMapOf(GENERATION to listIds)
    private val seeds = mutableMapOf<Long, Long?>()
    private var activeQueue = QUEUE_ID

    /** Held while a switch is under way. */
    private val switching = Mutex()

    /** The queue in the player while a switch has moved [activeQueue] on. */
    private var leavingQueue: Long? = null

    /** While set, reading the rows of the list added as [OTHER] waits for it: a slow database. */
    private var headGate: CompletableDeferred<Unit>? = null

    /** While set, writing a list's window waits for it. */
    private var windowGate: CompletableDeferred<Unit>? = null

    private val queues = mockk<QueueRepository>(relaxed = true) {
        coEvery { activeQueueId() } answers { activeQueue }
        coEvery { rowsOf(any()) } returns emptyList()
    }
    private val sources = mockk<QueueSourceRepository>(relaxed = true) {
        coEvery { sourceListOf(QUEUE_ID, any()) } answers {
            val generation = secondArg<Long>()
            lists[generation]?.let { SourceList(generation, it, seeds[generation]) }
        }
        coEvery { setSourceListSeed(QUEUE_ID, any(), any()) } answers { seeds[secondArg()] = thirdArg<Long?>() }
        coEvery { sourceGenerationsOf(QUEUE_ID) } answers { lists.keys.toList() }
        coEvery { deleteSourceLists(QUEUE_ID, any()) } answers { secondArg<List<Long>>().forEach(lists::remove) }
        coEvery { setSourceListWindow(QUEUE_ID, any(), any()) } coAnswers { windowGate?.await() }
    }
    private val persistence = mockk<QueuePersistence> {
        coEvery { betweenSwitches(any()) } coAnswers {
            switching.withLock { firstArg<suspend (Long) -> Unit>().invoke(leavingQueue ?: activeQueue) }
        }
    }
    private val trackDao = mockk<TrackDao> {
        coEvery { getTracksByIds(any()) } coAnswers {
            val ids = firstArg<List<Long>>()
            if (ids.any { it >= OTHER_FIRST_ID }) headGate?.await()
            ids.map(::track)
        }
        coEvery { getTrackMap(any()) } coAnswers { callOriginal() }
        coEvery { getTracksIn(any()) } coAnswers { callOriginal() }
    }
    private val castCoordinator = mockk<CastCoordinator> { every { isCasting } returns false }
    private val dispatcher = UnconfinedTestDispatcher()

    private lateinit var exoPlayer: ExoPlayer
    private lateinit var feeder: QueueSourceFeeder

    @Before
    fun setUp() {
        exoPlayer = ExoPlayer.Builder(ApplicationProvider.getApplicationContext())
            .setLooper(Looper.getMainLooper())
            .build()
        val endless = EndlessShufflePlayer(exoPlayer)
        feeder = QueueSourceFeeder(
            queues = queues,
            sources = sources,
            persistence = persistence,
            trackDao = trackDao,
            items = QueueItems(mockk<Service>(relaxed = true), trackDao),
            castCoordinator = castCoordinator,
            scope = TestScope(dispatcher),
            ioDispatcher = dispatcher,
        )
        feeder.attach(PlaybackHost(exoPlayer, endless, endless, mockk<MediaLibrarySession>(relaxed = true)))
    }

    @After
    fun tearDown() {
        feeder.detach()
        exoPlayer.release()
    }

    private fun tap(position: Int, generation: Long = GENERATION) {
        exoPlayer.setMediaItem(sourced(position, generation))
        feeder.sourceChanged()
        idle()
    }

    private fun sourced(position: Int, generation: Long = GENERATION) =
        handAdded(listIds[position]).fromSource(position, generation)

    private fun mediaIds() = (0 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it).mediaId }

    private fun idle() = repeat(IDLE_ROUNDS) { shadowOf(Looper.getMainLooper()).idle() }

    /** The source positions in playback order, and where the playing item stands among them. */
    private fun walk(): Pair<List<Int?>, Int> {
        val order = playbackOrder(exoPlayer.currentTimeline, exoPlayer.shuffleModeEnabled)
        val positions = order.map { exoPlayer.getMediaItemAt(it).sourcePosition() }
        return positions to order.indexOf(exoPlayer.currentMediaItemIndex)
    }

    /** The queue in playback order as (generation, position), null for an item added by hand. */
    private fun marks(): List<Pair<Long, Int>?> =
        playbackOrder(exoPlayer.currentTimeline, exoPlayer.shuffleModeEnabled).map { index ->
            val item = exoPlayer.getMediaItemAt(index)
            item.sourcePosition()?.let { position -> checkNotNull(item.sourceGeneration()) to position }
        }

    private fun current(): Int =
        playbackOrder(exoPlayer.currentTimeline, exoPlayer.shuffleModeEnabled).indexOf(exoPlayer.currentMediaItemIndex)

    private fun handAdded(id: Long) = QueueItems(mockk<Service>(relaxed = true), trackDao).of(track(id))

    private fun skip(times: Int) = repeat(times) {
        exoPlayer.seekToNextMediaItem()
        idle()
    }

    @Test
    fun `the tapped track gets the list after it and a little before it, in order`() {
        tap(500)

        val (positions, current) = walk()
        assertEquals(500, positions[current])
        assertEquals(((500 - current) until (500 - current + positions.size)).toList(), positions)
        assertTrue("ahead: ${positions.size - current - 1}", positions.size - current - 1 >= 50)
        assertTrue("behind: $current", current >= 20)
    }

    @Test
    fun `the window stops growing once both sides are long enough`() {
        tap(500)
        val settled = exoPlayer.mediaItemCount

        feeder.sourceChanged()
        idle()

        assertEquals(settled, exoPlayer.mediaItemCount)
        assertTrue(settled < LIST_SIZE / 2)
    }

    @Test
    fun `playing far on lets the far past go and keeps the window one stretch of the list`() {
        tap(500)

        repeat(400) {
            exoPlayer.seekToNextMediaItem()
            idle()
        }

        val (positions, current) = walk()
        assertEquals(900, positions[current])
        assertTrue("behind: $current", current <= 250)
        assertEquals(((900 - current) until (900 - current + positions.size)).toList(), positions)
    }

    @Test
    fun `shuffle walks the whole list from the playing track on`() {
        tap(500)

        exoPlayer.shuffleModeEnabled = true
        idle()

        val walkSeed = checkNotNull(seeds[GENERATION])
        val sequence = QueueSequence(listIds, walkSeed)
        val (positions, current) = walk()
        assertEquals(500, positions[current])
        assertTrue("window: ${positions.size}", positions.size - current > 50 && current > 0)
        val start = sequence.stepOf(500)
        val expected = (positions.indices).map { sequence.positionAt(start - current + it) }
        assertEquals(expected, positions)
    }

    @Test
    fun `an item added by hand is kept when shuffle rewalks the list`() {
        tap(500)
        exoPlayer.addMediaItem(handAdded(9_999))
        idle()

        exoPlayer.shuffleModeEnabled = true
        idle()

        assertTrue((0 until exoPlayer.mediaItemCount).any { exoPlayer.getMediaItemAt(it).mediaId == "9999" })
    }

    @Test
    fun `tracks queued by hand after the list do not stop it growing`() {
        tap(500)
        exoPlayer.addMediaItems((1..60).map { handAdded(9_000L + it) })
        idle()

        skip(200)

        val marks = marks()
        val current = current()
        assertEquals(GENERATION to 700, marks[current])
        assertTrue((1..50).all { marks[current + it] == GENERATION to 700 + it })
        assertTrue(marks.takeLast(60).all { it == null })
    }

    @Test
    fun `a long list put next plays right after the current track, and the interrupted one resumes after it`() {
        tap(500)
        lists[OTHER] = otherIds

        feeder.addSource(OTHER, QUEUE_ID, next = true)
        idle()

        val marks = marks()
        val current = current()
        val run = marks.drop(current + 1).takeWhile { it?.first == OTHER }
        assertEquals((0 until run.size).map { OTHER to it }, run)
        assertTrue("head: ${run.size}", run.size >= 50)
        assertEquals(GENERATION to 501, marks[current + 1 + run.size])
    }

    @Test
    fun `a list put next grows ahead of the list it interrupted`() {
        tap(500)
        lists[OTHER] = otherIds
        feeder.addSource(OTHER, QUEUE_ID, next = true)
        idle()

        skip(300)

        val marks = marks()
        val current = current()
        assertEquals(OTHER to 299, marks[current])
        val run = marks.drop(current).takeWhile { it?.first == OTHER }
        assertEquals((299 until 299 + run.size).map { OTHER to it }, run)
        assertTrue("ahead in the list put next: ${run.size}", run.size > 50)
        assertEquals(GENERATION to 501, marks[current + run.size])
    }

    @Test
    fun `a long list queued goes after what was queued by hand before it`() {
        tap(500)
        exoPlayer.addMediaItem(handAdded(9_999))
        idle()
        lists[OTHER] = otherIds

        feeder.addSource(OTHER, QUEUE_ID, next = false)
        idle()

        val marks = marks()
        val manual = marks.indexOf(null)
        assertTrue(marks.subList(0, manual).all { it?.first == GENERATION })
        assertEquals(OTHER to 0, marks[manual + 1])
        assertTrue(marks.drop(manual + 1).all { it?.first == OTHER })
    }

    @Test
    fun `a list put next while shuffled is walked shuffled, right after the current track`() {
        tap(500)
        exoPlayer.shuffleModeEnabled = true
        idle()
        lists[OTHER] = otherIds

        feeder.addSource(OTHER, QUEUE_ID, next = true)
        idle()

        val sequence = QueueSequence(otherIds, checkNotNull(seeds[OTHER]))
        val run = marks().drop(current() + 1).takeWhile { it?.first == OTHER }
        assertTrue("head: ${run.size}", run.size >= 50)
        assertEquals(run.indices.map { OTHER to sequence.positionAt(it) }, run)
    }

    @Test
    fun `adding a list drops the stored lists whose items were in the player and have all left it`() {
        tap(500)
        lists[STALE] = longArrayOf(1, 2, 3)
        feeder.addSource(STALE, QUEUE_ID, next = false)
        idle()
        val staleAt = (0 until exoPlayer.mediaItemCount).filter {
            exoPlayer.getMediaItemAt(it).sourceGeneration() == STALE
        }
        exoPlayer.removeMediaItems(staleAt.first(), staleAt.last() + 1)
        idle()
        lists[OTHER] = otherIds

        feeder.addSource(OTHER, QUEUE_ID, next = false)
        idle()

        assertEquals(setOf(GENERATION, OTHER), lists.keys)
    }

    @Test
    fun `a list written for the next add outlives the add before it`() {
        tap(500)
        lists[OTHER] = otherIds
        lists[SECOND] = otherIds
        feeder.addSource(OTHER, QUEUE_ID, next = false)
        idle()

        feeder.addSource(SECOND, QUEUE_ID, next = false)
        idle()

        assertTrue(marks().any { it?.first == SECOND })
        assertEquals(setOf(GENERATION, OTHER, SECOND), lists.keys)
    }

    @Test
    fun `a list queued in a queue switched away from while its head loads goes into that queue's stored rows`() {
        tap(500)
        lists[OTHER] = otherIds
        headGate = CompletableDeferred()
        feeder.addSource(OTHER, QUEUE_ID, next = false)
        idle()

        activeQueue = OTHER_QUEUE_ID
        exoPlayer.setMediaItem(handAdded(9_999))
        idle()
        checkNotNull(headGate).complete(Unit)
        idle()

        val rows = slot<List<QueueRow>>()
        coVerify { queues.saveRows(QUEUE_ID, capture(rows)) }
        assertTrue("head: ${rows.captured.size}", rows.captured.size >= 50)
        val marked = rows.captured.map { it.sourceGeneration to it.sourcePosition }
        assertEquals(marked.indices.map { OTHER to it }, marked)
        assertEquals(listOf("9999"), mediaIds())
        assertEquals(setOf(GENERATION, OTHER), lists.keys)
    }

    @Test
    fun `a list queued in a queue being switched back to goes into the player once it holds that queue`() {
        activeQueue = OTHER_QUEUE_ID
        exoPlayer.setMediaItem(handAdded(9_999))
        idle()
        lists[OTHER] = otherIds
        switching.tryLock()

        feeder.addSource(OTHER, QUEUE_ID, next = false)
        idle()
        activeQueue = QUEUE_ID
        tap(500)
        switching.unlock()
        idle()

        coVerify(exactly = 0) { queues.saveRows(any(), any()) }
        assertEquals(OTHER, marks().last()?.first)
        assertTrue(marks().any { it?.first == GENERATION })
    }

    @Test
    fun `a list queued while its queue is active but not loaded yet stays out of the queue being left`() {
        activeQueue = QUEUE_ID
        leavingQueue = OTHER_QUEUE_ID
        exoPlayer.setMediaItem(handAdded(9_999))
        idle()
        lists[OTHER] = otherIds
        switching.tryLock()

        feeder.addSource(OTHER, QUEUE_ID, next = false)
        idle()
        val whileLeaving = mediaIds()
        leavingQueue = null
        tap(500)
        switching.unlock()
        idle()

        assertEquals(listOf("9999"), whileLeaving)
        assertEquals(OTHER, marks().last()?.first)
    }

    @Test
    fun `a list queued while a new one starts in the same queue is dropped`() {
        tap(500)
        lists[OTHER] = otherIds
        headGate = CompletableDeferred()
        feeder.addSource(OTHER, QUEUE_ID, next = false)
        idle()

        // Playing a long list replaces every list the queue held.
        lists.clear()
        lists[REPLAYED] = listIds
        tap(100, REPLAYED)
        checkNotNull(headGate).complete(Unit)
        idle()

        assertTrue(marks().none { it?.first == OTHER })
        assertTrue(marks().all { it?.first == REPLAYED })
    }

    @Test
    fun `a pass that was writing when the queue was replaced leaves the new queue alone`() {
        windowGate = CompletableDeferred()
        // Far enough in that the pass lets the far past go.
        exoPlayer.setMediaItems((0 until 400).map { sourced(it) }, 300, 0L)
        idle()

        exoPlayer.setMediaItems((1..3).map { handAdded(9_000L + it) })
        idle()
        checkNotNull(windowGate).complete(Unit)
        idle()

        assertEquals(listOf("9001", "9002", "9003"), mediaIds())
    }

    @Test
    fun `dismissing drops the lists still being added and those the player held`() {
        tap(500)
        lists[OTHER] = otherIds
        lists[SECOND] = otherIds
        headGate = CompletableDeferred()
        feeder.addSource(OTHER, QUEUE_ID, next = false)
        idle()
        feeder.addSource(SECOND, QUEUE_ID, next = false)

        feeder.dismiss()
        exoPlayer.clearMediaItems()
        idle()
        checkNotNull(headGate).complete(Unit)
        idle()

        assertEquals(0, exoPlayer.mediaItemCount)
        assertEquals(emptySet<Long>(), lists.keys)
    }

    /** The list's source positions in playback order. */
    private fun ownPositions() = marks().mapNotNull { it?.takeIf { mark -> mark.first == GENERATION }?.second }

    private fun timelineIndexOf(position: Int) =
        (0 until exoPlayer.mediaItemCount).first { exoPlayer.getMediaItemAt(it).sourcePosition() == position }

    @Test
    fun `an item removed from the end of the window stays out when it grows`() {
        tap(500)
        val removed = ownPositions().last()
        exoPlayer.removeMediaItem(timelineIndexOf(removed))
        idle()

        skip(150)

        val positions = ownPositions()
        assertTrue("grown to ${positions.last()}", positions.last() > removed + 50)
        assertEquals((positions.first()..positions.last()).filter { it != removed }, positions)
    }

    @Test
    fun `an item moved from the start to the end is not loaded again`() {
        tap(500)
        val moved = ownPositions()[1]
        exoPlayer.moveMediaItem(timelineIndexOf(moved), exoPlayer.mediaItemCount - 1)
        idle()

        skip(150)

        val positions = ownPositions()
        assertEquals(positions.size, positions.toSet().size)
        assertTrue("grown to ${positions.max()}", positions.max() > 700)
    }

    @Test
    fun `the last item of the window played next is not loaded again`() {
        tap(500)
        val moved = ownPositions().last()
        exoPlayer.moveMediaItem(timelineIndexOf(moved), exoPlayer.currentMediaItemIndex + 1)
        idle()

        skip(150)

        val positions = ownPositions()
        assertEquals(positions.size, positions.toSet().size)
        assertEquals(1, positions.count { it == moved })
        assertTrue("grown to ${positions.max()}", positions.max() > moved + 50)
    }

    @Test
    fun `an item removed from the end of a shuffled window stays out when it grows`() {
        // A stored seed, so the tapped track stands mid-walk.
        seeds[GENERATION] = SEED
        val sequence = QueueSequence(listIds, SEED)
        exoPlayer.shuffleModeEnabled = true
        tap(sequence.positionAt(500))
        val removed = ownPositions().last()
        exoPlayer.removeMediaItem(timelineIndexOf(removed))
        idle()

        skip(150)

        val steps = ownPositions().map(sequence::stepOf)
        val removedStep = sequence.stepOf(removed)
        assertTrue("grown to step ${steps.last()}", steps.last() > removedStep + 50)
        assertEquals((steps.first()..steps.last()).filter { it != removedStep }, steps)
    }

    @Test
    fun `an item removed from the start of the window stays out when it grows backwards`() {
        tap(500)
        val removed = ownPositions().first()
        exoPlayer.removeMediaItem(timelineIndexOf(removed))
        idle()

        repeat(140) {
            exoPlayer.seekToPreviousMediaItem()
            idle()
        }

        val positions = ownPositions()
        assertTrue("grown back to ${positions.first()}", positions.first() < removed)
        assertEquals((positions.first()..positions.last()).filter { it != removed }, positions)
    }

    @Test
    fun `an item removed from the end and put back after the window grew is there once`() {
        tap(500)
        val removed = ownPositions().last()
        val at = timelineIndexOf(removed)
        exoPlayer.removeMediaItem(at)
        idle()
        skip(100)

        exoPlayer.addMediaItem(at, sourced(removed))
        idle()

        val positions = ownPositions()
        assertTrue("grown to ${positions.last()}", positions.last() > removed)
        assertEquals((positions.first()..positions.last()).toList(), positions)
    }

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Artist",
        duration = 180_000L,
        filePath = "/music/track$id.mp3",
        fileName = "track$id.mp3",
        fileSize = 0L,
    )

    private companion object {
        const val QUEUE_ID = 1L
        const val GENERATION = 77L
        const val OTHER = 88L
        const val STALE = 99L
        const val REPLAYED = 111L
        const val SECOND = 122L
        const val SEED = 42L
        const val OTHER_QUEUE_ID = 2L
        const val OTHER_FIRST_ID = 100_001L
        const val LIST_SIZE = 2_000

        /** Each pass changes the timeline once, and the next one runs after the player reports it. */
        const val IDLE_ROUNDS = 20
    }
}
