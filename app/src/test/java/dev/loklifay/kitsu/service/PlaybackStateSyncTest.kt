package dev.loklifay.kitsu.service

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaBrowser
import dev.loklifay.kitsu.domain.model.PlaybackStatus
import dev.loklifay.kitsu.service.playback.Favorite
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlaybackStateSyncTest {

    private val browser = mockk<MediaBrowser>(relaxed = true)
    private val events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 8)

    private val favorite = MutableStateFlow<Favorite?>(null)

    private val sync = PlaybackStateSync(
        scope = TestScope(UnconfinedTestDispatcher()),
        controller = { browser },
        events = events,
        favorite = favorite,
    )

    private fun item(id: Long, title: String = "Track $id") = MediaItem.Builder()
        .setMediaId(id.toString())
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
        .build()

    @Before
    fun setUp() {
        every { browser.currentMediaItem } returns item(1)
        every { browser.currentMediaItemIndex } returns 2
        every { browser.currentPosition } returns 45_000L
        every { browser.duration } returns 200_000L
        every { browser.bufferedPosition } returns 60_000L
        every { browser.playbackParameters } returns PlaybackParameters(1f)
        every { browser.mediaItemCount } returns 10
        every { browser.playerError } returns null
        every { browser.playbackState } returns Player.STATE_READY
        every { browser.isPlaying } returns true
        every { browser.playWhenReady } returns true
        every { browser.previousMediaItemIndex } returns C.INDEX_UNSET
        every { browser.nextMediaItemIndex } returns C.INDEX_UNSET
        every { browser.isCommandAvailable(any()) } returns false
    }

    @Test
    fun `a sync carries what the session reports`() {
        sync.sync()

        val state = sync.playbackState.value
        assertEquals(PlaybackStatus.PLAYING, state.playbackStatus)
        assertEquals("Track 1", state.currentTrack?.title)
        assertEquals(2, state.currentIndex)
        assertEquals(45_000L, state.positionMs)
        assertEquals(200_000L, state.durationMs)
        assertEquals(10, state.queueSize)
    }

    @Test
    fun `an error outranks whatever the playback state says`() {
        every { browser.playerError } returns mockk<PlaybackException>(relaxed = true)

        sync.sync()

        assertEquals(PlaybackStatus.ERROR, sync.playbackState.value.playbackStatus)
    }

    @Test
    fun `an unprepared player takes the length off the queue item`() {
        // What a queue restored into an idle player looks like: the item knows how long it is, the
        // player does not, and every progress bar divides by the answer.
        every { browser.duration } returns C.TIME_UNSET
        every { browser.currentMediaItem } returns MediaItem.Builder()
            .setMediaId("1")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track 1").setDurationMs(200_000L).build())
            .build()

        sync.sync()

        assertEquals(200_000L, sync.playbackState.value.durationMs)
    }

    /**
     * Skip-silence ends a track before its file does. The progress bar spans what plays, while the track
     * keeps the file's length: LRCLIB matches lyrics by it, and ListenBrainz is told it.
     */
    @Test
    fun `a trimmed track plays shorter than it is`() {
        every { browser.duration } returns 190_000L
        every { browser.currentMediaItem } returns MediaItem.Builder()
            .setMediaId("1")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track 1").setDurationMs(200_000L).build())
            .build()

        sync.sync()

        assertEquals(190_000L, sync.playbackState.value.durationMs)
        assertEquals(200_000L, sync.playbackState.value.currentTrack?.duration)
    }

    /** Every seek rebuffers for a moment; reading that as a pause flashed the play button. */
    @Test
    fun `the rebuffer after a seek still reads as playing`() {
        every { browser.playbackState } returns Player.STATE_BUFFERING
        every { browser.isPlaying } returns false

        sync.sync()

        assertEquals(PlaybackStatus.PLAYING, sync.playbackState.value.playbackStatus)
    }

    @Test
    fun `a paused player stays paused while it buffers`() {
        every { browser.playbackState } returns Player.STATE_BUFFERING
        every { browser.isPlaying } returns false
        every { browser.playWhenReady } returns false

        sync.sync()

        assertEquals(PlaybackStatus.PAUSED, sync.playbackState.value.playbackStatus)
    }

    @Test
    fun `a finished queue reads as paused rather than playing`() {
        every { browser.playbackState } returns Player.STATE_ENDED
        every { browser.isPlaying } returns false

        sync.sync()

        assertEquals(PlaybackStatus.PAUSED, sync.playbackState.value.playbackStatus)
    }

    @Test
    fun `the heart follows the one the service shows and survives the next sync`() {
        sync.sync()
        assertFalse(sync.playbackState.value.currentTrack?.isFavorite == true)

        favorite.value = Favorite(trackId = 1L, isFavorite = true)
        assertTrue(sync.playbackState.value.currentTrack?.isFavorite == true)

        sync.sync()
        assertTrue(sync.playbackState.value.currentTrack?.isFavorite == true)

        favorite.value = Favorite(trackId = 1L, isFavorite = false)
        assertFalse(sync.playbackState.value.currentTrack?.isFavorite == true)
    }

    @Test
    fun `next stays available past the end of a shuffled queue`() {
        every { browser.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) } returns true

        sync.sync()

        val neighbours = sync.queueNeighbours.value
        assertTrue(neighbours.canSkipNext)
        assertNull(neighbours.next)
    }

    @Test
    fun `neighbours are read off the timeline, which already resolves shuffle`() {
        every { browser.previousMediaItemIndex } returns 4
        every { browser.nextMediaItemIndex } returns 7
        every { browser.getMediaItemAt(4) } returns item(41, "Previous")
        every { browser.getMediaItemAt(7) } returns item(71, "Next")
        every { browser.isCommandAvailable(any()) } returns true

        sync.sync()

        assertEquals("Previous", sync.queueNeighbours.value.previous?.title)
        assertEquals("Next", sync.queueNeighbours.value.next?.title)
        assertTrue(sync.queueNeighbours.value.canSkipPrevious)
    }

    /** Endless shuffle goes round from the head of the order to its tail, which the timeline does not. */
    @Test
    fun `previous at the head of an endless shuffle shows the tail it goes round to`() {
        val timeline = mockk<Timeline>(relaxed = true)
        every { browser.shuffleModeEnabled } returns true
        every { browser.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) } returns true
        every { browser.currentTimeline } returns timeline
        every { timeline.getLastWindowIndex(true) } returns 9
        every { browser.getMediaItemAt(9) } returns item(91, "Tail")

        sync.sync()

        assertEquals("Tail", sync.queueNeighbours.value.previous?.title)
        assertTrue(sync.queueNeighbours.value.canSkipPrevious)
    }

    /** The queue lives in the service; once the session is gone there is nothing left to resume. */
    @Test
    fun `losing the session clears the state`() {
        sync.sync()

        sync.onDisconnected()

        assertNull(sync.playbackState.value.currentTrack)
        assertEquals(PlaybackStatus.IDLE, sync.playbackState.value.playbackStatus)
        assertNull(sync.queueNeighbours.value.next)
    }

    /** "Stop after N tracks" would read a reset to zero and back as tracks played. */
    @Test
    fun `the track counters survive losing the session`() {
        val listener = slot<Player.Listener>()
        every { browser.addListener(capture(listener)) } returns Unit
        sync.onConnected()
        listener.captured.onMediaItemTransition(item(2), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        listener.captured.onPlaybackStateChanged(Player.STATE_ENDED)

        sync.onDisconnected()

        assertEquals(1, sync.playbackState.value.trackTransitions)
        assertEquals(1, sync.playbackState.value.queueEnds)
    }

    /**
     * A drag renumbers the timeline but keeps size and current index, so without a version the states
     * compare equal and the flow never emits.
     */
    @Test
    fun `a reorder shows up in the state even though nothing else moved`() {
        val listener = slot<Player.Listener>()
        every { browser.addListener(capture(listener)) } returns Unit
        sync.onConnected()
        val before = sync.playbackState.value

        listener.captured.onTimelineChanged(
            mockk<Timeline>(relaxed = true),
            Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED,
        )

        val after = sync.playbackState.value
        assertNotEquals(before, after)
        assertEquals(before.queueSize, after.queueSize)
        assertEquals(before.currentIndex, after.currentIndex)
    }

    /** A source update arrives each time a track is prepared, and counting it would rebuild the queue screen. */
    @Test
    fun `a track being prepared does not renumber the queue`() {
        val listener = slot<Player.Listener>()
        every { browser.addListener(capture(listener)) } returns Unit
        sync.onConnected()
        val before = sync.playbackState.value.queueVersion

        listener.captured.onTimelineChanged(
            mockk<Timeline>(relaxed = true),
            Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE,
        )

        assertEquals(before, sync.playbackState.value.queueVersion)
    }

    @Test
    fun `a seek moves the reported position before the session confirms it`() {
        sync.sync()

        sync.previewSeek(90_000L)

        assertEquals(90_000L, sync.playbackState.value.positionMs)
    }
}
