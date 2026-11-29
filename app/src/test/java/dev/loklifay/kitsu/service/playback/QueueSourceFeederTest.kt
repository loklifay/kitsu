@file:androidx.annotation.OptIn(UnstableApi::class)

package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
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
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

    private val queues = mockk<QueueRepository>(relaxed = true) {
        coEvery { activeQueueId() } returns QUEUE_ID
    }
    private val sources = mockk<QueueSourceRepository>(relaxed = true) {
        coEvery { sourceListOf(QUEUE_ID, any()) } answers {
            val generation = secondArg<Long>()
            lists[generation]?.let { SourceList(generation, it, seeds[generation]) }
        }
        coEvery { setSourceListSeed(QUEUE_ID, any(), any()) } answers { seeds[secondArg()] = thirdArg<Long?>() }
        coEvery { sourceGenerationsOf(QUEUE_ID) } answers { lists.keys.toList() }
        coEvery { deleteSourceLists(QUEUE_ID, any()) } answers { secondArg<List<Long>>().forEach(lists::remove) }
    }
    private val trackDao = mockk<TrackDao> {
        val ids = slot<List<Long>>()
        coEvery { getTracksByIds(capture(ids)) } answers { ids.captured.map(::track) }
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

    private fun tap(position: Int) {
        val item = QueueItems(mockk<Service>(relaxed = true), trackDao).of(track(listIds[position]))
        exoPlayer.setMediaItem(item.fromSource(position, GENERATION))
        feeder.sourceChanged()
        idle()
    }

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

        feeder.addSource(OTHER, next = true)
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
        feeder.addSource(OTHER, next = true)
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

        feeder.addSource(OTHER, next = false)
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

        feeder.addSource(OTHER, next = true)
        idle()

        val sequence = QueueSequence(otherIds, checkNotNull(seeds[OTHER]))
        val run = marks().drop(current() + 1).takeWhile { it?.first == OTHER }
        assertTrue("head: ${run.size}", run.size >= 50)
        assertEquals(run.indices.map { OTHER to sequence.positionAt(it) }, run)
    }

    @Test
    fun `adding a list drops the stored lists none of whose items are left in the player`() {
        tap(500)
        lists[STALE] = longArrayOf(1, 2, 3)
        lists[OTHER] = otherIds

        feeder.addSource(OTHER, next = false)
        idle()

        assertEquals(setOf(GENERATION, OTHER), lists.keys)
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
        const val OTHER_FIRST_ID = 100_001L
        const val LIST_SIZE = 2_000

        /** Each pass changes the timeline once, and the next one runs after the player reports it. */
        const val IDLE_ROUNDS = 20
    }
}
