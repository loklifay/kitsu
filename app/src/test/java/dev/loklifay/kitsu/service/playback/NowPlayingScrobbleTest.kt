package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.domain.service.LyricsParserService
import dev.loklifay.kitsu.domain.service.ScrobblerService
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.util.ElapsedClock
import dev.loklifay.kitsu.util.WallClock
import dev.loklifay.kitsu.widget.WidgetPublisher
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NowPlayingScrobbleTest {

    private var now = 1_000_000L

    private val scrobbler = mockk<ScrobblerService>(relaxed = true)
    private val player = mockk<Player>(relaxed = true)
    private val listeners = mutableListOf<Player.Listener>()

    @Before
    fun setUp() {
        val dispatcher = StandardTestDispatcher()
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        every { player.addListener(capture(listeners)) } returns Unit
        every { player.isPlaying } returns false
        every { player.playbackParameters } returns PlaybackParameters.DEFAULT
        val timer = ListeningTimer(clock = WallClock { now }, elapsed = ElapsedClock { now })
        val publisher = NowPlayingPublisher(
            service = mockk<Service> { every { applicationContext } returns appContext },
            lyricsResolver = { mockk(relaxed = true) },
            lyricsParser = LyricsParserService(),
            lyricsOffsets = mockk<LyricsOffsetDao>(relaxed = true),
            userLyrics = mockk(relaxed = true),
            preferences = mockk(relaxed = true),
            scrobblerService = { scrobbler },
            listeningTimer = timer,
            nowPlayingFavorite = NowPlayingFavorite(mockk(relaxed = true), TestScope(dispatcher), dispatcher),
            widgetPublisher = mockk<WidgetPublisher>(relaxed = true) {
                every { lyricsWidgetPlaced } returns MutableStateFlow(false)
            },
            ioDispatcher = dispatcher,
            scope = TestScope(dispatcher),
            writeScope = TestScope(dispatcher),
        )
        val host = PlaybackHost(
            exoPlayer = mockk<ExoPlayer>(relaxed = true),
            endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
            sessionPlayer = player,
            session = mockk<MediaLibrarySession>(relaxed = true),
        )
        timer.attach(host)
        publisher.attach(host)
    }

    private fun dispatch(event: Player.Listener.() -> Unit) = listeners.toList().forEach(event)

    private fun chooseTrack(id: Long) {
        val chosen = MediaItem.Builder()
            .setMediaId(id.toString())
            .setMediaMetadata(MediaMetadata.Builder().setDurationMs(DURATION_MS).build())
            .build()
        every { player.currentMediaItem } returns chosen
        dispatch { onMediaItemTransition(chosen, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) }
    }

    private fun setPlaying(playing: Boolean) {
        every { player.isPlaying } returns playing
        dispatch { onIsPlayingChanged(playing) }
    }

    @Test
    fun `a track chosen while paused is announced at its first sound and not again on resume`() {
        chooseTrack(1)
        verify(exactly = 0) { scrobbler.onTrackStarted(any(), any()) }

        now += 3_600_000
        val firstSoundAt = now
        setPlaying(true)
        now += DURATION_MS / 2
        setPlaying(false)
        now += 60_000
        setPlaying(true)
        chooseTrack(2)

        verify(exactly = 1) { scrobbler.onTrackStarted(match { it.id == 1L }, firstSoundAt) }
        verify(exactly = 1) { scrobbler.onTrackHeard(firstSoundAt) }
        verify(exactly = 1) { scrobbler.onTrackStarted(match { it.id == 2L }, now) }
    }

    @Test
    fun `the last track played again after the queue ended is announced and submitted again`() {
        chooseTrack(1)
        setPlaying(true)
        repeat(2) {
            val startedAt = now
            verify(exactly = 1) { scrobbler.onTrackStarted(match { it.id == 1L }, startedAt) }
            now += DURATION_MS
            dispatch { onPlaybackStateChanged(Player.STATE_ENDED) }
            setPlaying(false)
            verify(exactly = 1) { scrobbler.onTrackHeard(startedAt) }
            now += 60_000
            setPlaying(true)
        }
    }

    private companion object {
        const val DURATION_MS = 200_000L
    }
}
