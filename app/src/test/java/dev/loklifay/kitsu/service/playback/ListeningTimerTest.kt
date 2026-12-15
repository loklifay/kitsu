package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.util.ElapsedClock
import dev.loklifay.kitsu.util.WallClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The single place that answers "how long was this actually heard". Timing from the track's start
 * would count a pause as listening, which feeds both the statistics and the scrobble threshold.
 */
@RunWith(RobolectricTestRunner::class)
class ListeningTimerTest {

    private var now = 1_000_000L
    private var elapsed = 5_000L

    /** Both clocks move together unless a test sets the wall clock on its own. */
    private fun advance(ms: Long) {
        now += ms
        elapsed += ms
    }

    private val player = mockk<Player>(relaxed = true)
    private val listener = slot<Player.Listener>()

    private lateinit var timer: ListeningTimer

    @Before
    fun setUp() {
        every { player.addListener(capture(listener)) } returns Unit
        every { player.playbackState } returns Player.STATE_READY
        every { player.isPlaying } returns true
        every { player.playbackParameters } returns PlaybackParameters.DEFAULT

        attachTimer()
    }

    private fun attachTimer() {
        timer = ListeningTimer(clock = WallClock { now }, elapsed = ElapsedClock { elapsed })
        timer.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
    }

    private fun item(id: Long, durationMs: Long = 0L) = MediaItem.Builder()
        .setMediaId(id.toString())
        .setMediaMetadata(MediaMetadata.Builder().setDurationMs(durationMs).build())
        .build()

    private fun startTrack(id: Long, durationMs: Long = 0L) {
        val started = item(id, durationMs)
        every { player.currentMediaItem } returns started
        listener.captured.onMediaItemTransition(started, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
    }

    private fun setPlaying(playing: Boolean) {
        every { player.isPlaying } returns playing
        listener.captured.onIsPlayingChanged(playing)
    }

    @Test
    fun `a listen is closed by the transition that starts the next track`() {
        startTrack(1)
        advance(30_000)
        startTrack(2)

        val listen = timer.lastListen
        assertEquals(1L, listen?.trackId)
        assertEquals(30_000L, listen?.playedMs)
    }

    /** The user or the network setting the clock back mid-track takes no listening time away. */
    @Test
    fun `a clock set back while a track plays does not shorten the listen`() {
        startTrack(1)
        advance(30_000)
        now -= 3_600_000
        advance(30_000)
        startTrack(2)

        assertEquals(60_000L, timer.lastListen?.playedMs)
    }

    @Test
    fun `a track that runs into the next one was heard to its end`() {
        startTrack(1)
        advance(30_000)
        startTrack(2)

        assertTrue(timer.lastListen?.completed == true)
    }

    @Test
    fun `a skip leaves the track unfinished`() {
        startTrack(1)
        advance(30_000)
        listener.captured.onMediaItemTransition(item(2), Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)

        assertFalse(timer.lastListen?.completed == true)
    }

    @Test
    fun `paused time is not counted`() {
        startTrack(1)
        advance(10_000)
        listener.captured.onIsPlayingChanged(false)
        advance(3_600_000)
        listener.captured.onIsPlayingChanged(true)
        advance(20_000)
        startTrack(2)

        assertEquals(30_000L, timer.lastListen?.playedMs)
    }

    /** Nothing is heard until the player says it is playing, whatever the queue was filled with. */
    @Test
    fun `a track queued but never played is no listen`() {
        every { player.isPlaying } returns false

        startTrack(1)
        advance(60_000)
        startTrack(2)

        assertNull(timer.lastListen)
    }

    @Test
    fun `a track chosen while paused starts its listen at the first sound`() {
        every { player.isPlaying } returns false
        startTrack(1)
        advance(3_600_000)
        val firstSoundAt = now
        setPlaying(true)
        advance(30_000)
        setPlaying(false)
        advance(60_000)
        setPlaying(true)
        advance(10_000)

        assertEquals(firstSoundAt, timer.current()?.startedAtMs)
        assertEquals(40_000L, timer.current()?.playedMs)
        assertEquals(1, timer.listensOpened)
    }

    /** Play at the end of the queue seeks within the item, which is no transition. */
    @Test
    fun `playing the last track again after the queue ended is another listen`() {
        startTrack(1, durationMs = 200_000L)
        advance(200_000)
        listener.captured.onPlaybackStateChanged(Player.STATE_ENDED)
        setPlaying(false)
        advance(60_000)
        val againAt = now
        setPlaying(true)
        advance(200_000)
        listener.captured.onPlaybackStateChanged(Player.STATE_ENDED)

        assertEquals(1L, timer.lastListen?.trackId)
        assertEquals(againAt, timer.lastListen?.startedAtMs)
        assertEquals(200_000L, timer.lastListen?.playedMs)
        assertTrue(timer.lastListen?.heard == true)
    }

    @Test
    fun `an emptied queue closes the listen without opening another`() {
        startTrack(1)
        advance(20_000)
        listener.captured.onMediaItemTransition(null, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)

        assertEquals(20_000L, timer.lastListen?.playedMs)
        assertNull(timer.current())
    }

    /** A second end event must not hand the same listen out twice. */
    @Test
    fun `the end of the queue closes the listen once`() {
        startTrack(1)
        advance(200_000)
        every { player.playbackState } returns Player.STATE_ENDED
        listener.captured.onPlaybackStateChanged(Player.STATE_ENDED)
        assertEquals(200_000L, timer.lastListen?.playedMs)

        listener.captured.onPlaybackStateChanged(Player.STATE_ENDED)
        assertNull(timer.lastListen)
    }

    @Test
    fun `the listen in progress can be read without ending it`() {
        startTrack(1)
        advance(15_000)

        assertEquals(15_000L, timer.current()?.playedMs)
        assertEquals(15_000L, timer.current()?.playedMs)
    }

    @Test
    fun `half a track counts as heard`() {
        startTrack(1, durationMs = 300_000L)
        advance(150_000)
        startTrack(2)

        assertTrue(timer.lastListen?.heard == true)
    }

    @Test
    fun `a fifth of a track does not`() {
        startTrack(1, durationMs = 300_000L)
        advance(60_000)
        startTrack(2)

        assertFalse(timer.lastListen?.heard == true)
    }

    @Test
    fun `half a track is measured in the track, listening time in real time`() {
        startTrack(1, durationMs = 300_000L)
        advance(20_000)
        listener.captured.onPlaybackParametersChanged(PlaybackParameters(2f))
        advance(65_000)
        startTrack(2)

        assertEquals(85_000L, timer.lastListen?.playedMs)
        assertEquals(150_000L, timer.lastListen?.trackMs)
        assertTrue(timer.lastListen?.heard == true)
    }

    /** The speed may be set before the timer is attached, with no change event. */
    @Test
    fun `the speed the player already has counts from the first listen`() {
        every { player.playbackParameters } returns PlaybackParameters(2f)
        attachTimer()
        startTrack(1, durationMs = 300_000L)
        advance(80_000)

        assertEquals(160_000L, timer.current()?.trackMs)
        assertTrue(timer.current()?.heard == true)
    }

    @Test
    fun `the four minutes stay real time at any speed`() {
        listener.captured.onPlaybackParametersChanged(PlaybackParameters(2f))
        startTrack(1, durationMs = 3_600_000L)
        advance(180_000)
        startTrack(2)

        assertFalse(timer.lastListen?.heard == true)
    }

    /** A long track, or a stream with no length at all, is heard once four minutes have passed. */
    @Test
    fun `four minutes is enough however long the track is`() {
        startTrack(1, durationMs = 3_600_000L)
        advance(240_000)
        startTrack(2)

        assertTrue(timer.lastListen?.heard == true)
    }
}
