package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.Context
import android.os.PowerManager
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.domain.service.LyricsParserService
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.widget.WidgetPublisher
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * `updatePeriodMillis` bottoms out at half an hour, so the service runs its own clock, only while playing
 * with the screen on, and a burst of player callbacks collapses into one costly push.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WidgetPublishingTest {

    private val scheduler = TestCoroutineScheduler()
    private val player = mockk<Player>(relaxed = true)
    private val listener = slot<Player.Listener>()
    private val widgetPublisher = mockk<WidgetPublisher>(relaxed = true)
    private val appContext = ApplicationProvider.getApplicationContext<Context>()

    private fun attachPublisher(playing: Boolean = true, progressWidgets: Boolean = true): NowPlayingPublisher {
        every { player.isPlaying } returns playing
        every { player.currentMediaItem } returns null
        every { player.addListener(capture(listener)) } returns Unit
        every { widgetPublisher.hasProgressWidgets() } returns progressWidgets
        every { widgetPublisher.lyricsWidgetPlaced } returns MutableStateFlow(false)
        val service = mockk<Service> { every { applicationContext } returns appContext }
        val publisher = NowPlayingPublisher(
            service = service,
            lyricsResolver = { mockk(relaxed = true) },
            lyricsParser = LyricsParserService(),
            lyricsOffsets = mockk<LyricsOffsetDao> { every { observe(any()) } returns flowOf(null) },
            userLyrics = mockk(relaxed = true),
            preferences = mockk(relaxed = true),
            scrobblerService = { mockk(relaxed = true) },
            listeningTimer = mockk(relaxed = true),
            nowPlayingFavorite = mockk(relaxed = true),
            widgetPublisher = widgetPublisher,
            ioDispatcher = StandardTestDispatcher(scheduler),
            scope = TestScope(StandardTestDispatcher(scheduler)),
            writeScope = TestScope(StandardTestDispatcher(scheduler)),
        )
        publisher.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        return publisher
    }

    @Test
    fun `a playing player pushes the position once a second`() {
        attachPublisher()

        scheduler.advanceTimeBy(3_500)

        coVerify(exactly = 3) { widgetPublisher.publishProgress(any(), any(), any()) }
    }

    @Test
    fun `a paused player is never polled`() {
        attachPublisher(playing = false)

        scheduler.advanceTimeBy(3_500)

        coVerify(exactly = 0) { widgetPublisher.publishProgress(any(), any(), any()) }
    }

    @Test
    fun `nothing is pushed while no widget draws the position`() {
        attachPublisher(progressWidgets = false)

        scheduler.advanceTimeBy(3_500)

        coVerify(exactly = 0) { widgetPublisher.publishProgress(any(), any(), any()) }
    }

    @Test
    fun `nothing is pushed while the screen is off`() {
        shadowOf(appContext.getSystemService(PowerManager::class.java)).turnScreenOn(false)

        attachPublisher()
        scheduler.advanceTimeBy(3_500)

        coVerify(exactly = 0) { widgetPublisher.publishProgress(any(), any(), any()) }
    }

    @Test
    fun `pausing stops the clock`() {
        attachPublisher()
        scheduler.advanceTimeBy(3_500)

        every { player.isPlaying } returns false
        listener.captured.onIsPlayingChanged(false)
        clearMocks(widgetPublisher, answers = false)

        scheduler.advanceTimeBy(10_000)

        coVerify(exactly = 0) { widgetPublisher.publishProgress(any(), any(), any()) }
    }

    @Test
    fun `a burst of player callbacks is published once`() {
        attachPublisher()

        listener.captured.onPlaybackStateChanged(Player.STATE_READY)
        listener.captured.onIsPlayingChanged(true)
        listener.captured.onShuffleModeEnabledChanged(true)
        scheduler.advanceTimeBy(1)

        coVerify(exactly = 1) { widgetPublisher.publish(any(), any(), any()) }
    }

    @Test
    fun `detaching stops the clock`() {
        val publisher = attachPublisher()
        scheduler.advanceTimeBy(3_500)

        publisher.detach()
        clearMocks(widgetPublisher, answers = false)

        scheduler.advanceTimeBy(10_000)

        coVerify(exactly = 0) { widgetPublisher.publishProgress(any(), any(), any()) }
    }
}
