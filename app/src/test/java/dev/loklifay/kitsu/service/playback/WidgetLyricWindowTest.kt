package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.data.local.dao.UserLyricsDao
import dev.loklifay.kitsu.domain.service.LocalLyrics
import dev.loklifay.kitsu.domain.service.LyricsParserService
import dev.loklifay.kitsu.domain.service.LyricsResult
import dev.loklifay.kitsu.domain.service.LyricsService
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.domain.service.UserLyrics
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.widget.WidgetPublisher
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The 4x4 widget's lyric window: the sung line and the next. Plain text has no position to follow, so
 * it gets a still frame of its first two lines; the user's offset applies as in the lyrics panel.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WidgetLyricWindowTest {

    private val scheduler = TestCoroutineScheduler()
    private val player = mockk<Player>(relaxed = true)
    private val listener = slot<Player.Listener>()
    private val widgetPublisher = mockk<WidgetPublisher>(relaxed = true)
    private val lyricsService = mockk<LyricsService>()
    private val lyricsOffsets = mockk<LyricsOffsetDao>()
    private val preferences = mockk<UserPreferencesRepository>()

    private fun publishedAt(
        positionMs: Long,
        cached: LyricsResult?,
        offsetMs: Long? = null,
        translation: Boolean = false,
        fetchedLater: LyricsResult? = null,
    ): Pair<String, String> {
        start(positionMs, cached, offsetMs, translation, fetchedLater)

        val line = slot<String>()
        val nextLine = slot<String>()
        coVerify { widgetPublisher.publishProgress(any(), capture(line), capture(nextLine)) }
        return line.captured to nextLine.captured
    }

    private fun start(
        positionMs: Long,
        cached: LyricsResult?,
        offsetMs: Long? = null,
        translation: Boolean = false,
        fetchedLater: LyricsResult? = null,
        lyricsWidgetPlaced: StateFlow<Boolean> = MutableStateFlow(true),
    ) {
        if (fetchedLater == null) {
            coEvery { lyricsService.cachedLyrics(any(), any(), any()) } returns cached
            every { lyricsService.cachedAnswerChanges(any(), any(), any()) } returns emptyFlow()
        } else {
            coEvery { lyricsService.cachedLyrics(any(), any(), any()) } returnsMany listOf(cached, fetchedLater)
            every { lyricsService.cachedAnswerChanges(any(), any(), any()) } returns flow {
                delay(200)
                emit(Unit)
            }
        }
        every { lyricsOffsets.observe(any()) } returns flowOf(offsetMs)
        every {
            preferences.preferenceFlow(PreferenceKeys.WIDGET_LYRICS_TRANSLATION, false)
        } returns flowOf(translation)
        val io = StandardTestDispatcher(scheduler)
        val parser = LyricsParserService()
        val userLyrics = UserLyrics(mockk<UserLyricsDao> { coEvery { find(any()) } returns null }, parser, { 0L }, io)
        every { player.isPlaying } returns true
        every { player.currentPosition } returns positionMs
        every { player.currentMediaItem } returns TRACK
        every { player.addListener(capture(listener)) } returns Unit
        every { widgetPublisher.hasProgressWidgets() } returns true
        every { widgetPublisher.lyricsWidgetPlaced } returns lyricsWidgetPlaced

        NowPlayingPublisher(
            service = mockk<Service> { every { applicationContext } returns appContext },
            lyricsResolver = {
                val localLyrics = LocalLyrics(FileMutations())
                TrackLyricsResolver(userLyrics, localLyrics, mockk(), lyricsService, parser, preferences, io)
            },
            lyricsParser = parser,
            lyricsOffsets = lyricsOffsets,
            userLyrics = userLyrics,
            preferences = preferences,
            scrobblerService = { mockk(relaxed = true) },
            listeningTimer = mockk(relaxed = true),
            nowPlayingFavorite = mockk(relaxed = true),
            widgetPublisher = widgetPublisher,
            ioDispatcher = io,
            scope = TestScope(StandardTestDispatcher(scheduler)),
            writeScope = TestScope(StandardTestDispatcher(scheduler)),
        ).attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        listener.captured.onMediaItemTransition(TRACK, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        scheduler.advanceTimeBy(1_500)
    }

    private val appContext = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `an LRC gives the line under the position and the one after it`() {
        val window = publishedAt(16_000, synced("[00:12.34]Первая\n[00:15.00]Вторая\n[00:20.00]Третья"))

        assertEquals("Вторая" to "Третья", window)
    }

    /** The read-ahead fills the cache after the track started; the widget must not stay blank until the next one. */
    @Test
    fun `lyrics fetched while the track plays reach the widget`() {
        val window = publishedAt(16_000, cached = null, fetchedLater = synced("[00:12.34]Первая\n[00:15.00]Вторая"))

        assertEquals("Вторая" to "", window)
    }

    @Test
    fun `before the first timestamp only the opening line is announced`() {
        val window = publishedAt(1_000, synced("[00:12.34]Первая\n[00:15.00]Вторая"))

        assertEquals("" to "Первая", window)
    }

    @Test
    fun `the last line has nothing after it`() {
        val window = publishedAt(30_000, synced("[00:12.34]Первая\n[00:15.00]Вторая"))

        assertEquals("Вторая" to "", window)
    }

    @Test
    fun `enhanced word marks are not printed`() {
        val window = publishedAt(16_000, synced("[00:12.34]<00:12.34>Hey <00:12.90>Jude"))

        assertEquals("Hey Jude" to "", window)
    }

    @Test
    fun `a timestamp with no words is not a line`() {
        val window = publishedAt(16_000, synced("[00:00.00]\n[00:05.00]Words\n[00:30.00]Later"))

        assertEquals("Words" to "Later", window)
    }

    @Test
    fun `an offset that shows the lyrics sooner moves the window ahead`() {
        val window = publishedAt(
            positionMs = 14_000,
            cached = synced("[00:12.34]Первая\n[00:15.00]Вторая\n[00:20.00]Третья"),
            offsetMs = 1_500,
        )

        assertEquals("Вторая" to "Третья", window)
    }

    @Test
    fun `a translation is not announced as the next line`() {
        val window = publishedAt(13_000, synced("[00:12.34]Hello\n[00:12.34]Привет\n[00:15.00]World"))

        assertEquals("Hello" to "World", window)
    }

    @Test
    fun `set to show translations, the widget puts the sung line's under it`() {
        val window = publishedAt(
            positionMs = 13_000,
            cached = synced("[00:12.34]Hello\n[00:12.34]Привет\n[00:15.00]World"),
            translation = true,
        )

        assertEquals("Hello" to "Привет", window)
    }

    @Test
    fun `a line without a translation still announces the next one`() {
        val window = publishedAt(
            positionMs = 16_000,
            cached = synced("[00:12.34]Hello\n[00:12.34]Привет\n[00:15.00]World\n[00:20.00]End"),
            translation = true,
        )

        assertEquals("World" to "End", window)
    }

    @Test
    fun `plain text stands still at its first two lines`() {
        val window = publishedAt(200_000, LyricsResult(plainLyrics = "Первая\nВторая\nТретья", provider = "lrclib"))

        assertEquals("Первая" to "Вторая", window)
    }

    @Test
    fun `a track with nothing cached shows no lyrics`() {
        val window = publishedAt(16_000, null)

        assertEquals("" to "", window)
    }

    @Test
    fun `an instrumental marker carries no text`() {
        val window = publishedAt(16_000, LyricsResult(provider = "lrclib", isInstrumental = true))

        assertEquals("" to "", window)
    }

    @Test
    fun `no lyrics are read while no 4x4 widget is placed`() {
        start(16_000, synced("[00:12.34]Первая\n[00:15.00]Вторая"), lyricsWidgetPlaced = MutableStateFlow(false))

        coVerify(exactly = 0) { lyricsService.cachedLyrics(any(), any(), any()) }
    }

    @Test
    fun `a 4x4 widget placed mid-track gets the sung line at once`() {
        val placed = MutableStateFlow(false)
        start(16_000, synced("[00:12.34]Первая\n[00:15.00]Вторая\n[00:20.00]Третья"), lyricsWidgetPlaced = placed)
        clearMocks(widgetPublisher, lyricsService, answers = false)

        placed.value = true
        scheduler.advanceTimeBy(100)

        coVerify(exactly = 1) { lyricsService.cachedLyrics(any(), any(), any()) }
        coVerify { widgetPublisher.publish(any(), "Вторая", "Третья") }
    }

    private fun synced(lrc: String) = LyricsResult(syncedLyrics = lrc, provider = "lrclib")

    private companion object {
        val TRACK: MediaItem = MediaItem.Builder()
            .setMediaId("1")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").setArtist("Artist").build())
            .build()
    }
}
