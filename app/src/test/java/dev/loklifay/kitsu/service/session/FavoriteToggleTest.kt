package dev.loklifay.kitsu.service.session

import android.app.Service
import android.database.sqlite.SQLiteException
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.MediaItemMapper.isFavorite
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.playback.NowPlayingFavorite
import dev.loklifay.kitsu.util.Constants
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The heart lives in the queue item's extras, and replacing the item restarts a Cast track from the
 * top, so while playback is remote [NowPlayingFavorite] holds the flag instead.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FavoriteToggleTest {

    private val scope = TestScope(UnconfinedTestDispatcher())

    /** The row's flag. A write waits for [writesGate] and fails with [writeFailure] when set. */
    private val stored = MutableStateFlow(false)
    private var writesGate: CompletableDeferred<Unit>? = null
    private var writeFailure: SQLiteException? = null
    private val trackDao = mockk<TrackDao> {
        every { observeFavorite(any()) } returns stored
        coEvery { setFavorite(any(), any()) } coAnswers {
            writesGate?.await()
            writeFailure?.let { throw it }
            stored.value = secondArg()
        }
    }
    private val castCoordinator = mockk<CastCoordinator>(relaxed = true)
    private val nowPlayingFavorite = NowPlayingFavorite(trackDao, scope, UnconfinedTestDispatcher(scope.testScheduler))
    private val player = mockk<Player>(relaxed = true)
    private val replaced = slot<MediaItem>()
    private val listener = slot<Player.Listener>()

    private var currentItem = item(isFavorite = false)

    private fun item(isFavorite: Boolean) = MediaItem.Builder()
        .setMediaId("7")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Numb")
                .setExtras(Bundle().apply { putBoolean(Constants.EXTRA_IS_FAVORITE, isFavorite) })
                .build(),
        )
        .build()

    @Before
    fun setUp() {
        every { castCoordinator.isCasting } returns false
        every { castCoordinator.sessionStarted } returns MutableSharedFlow()
        every { player.addListener(capture(listener)) } returns Unit
        every { player.currentMediaItem } answers { currentItem }
        every { player.currentMediaItemIndex } returns 3
        every { player.replaceMediaItem(any(), capture(replaced)) } answers { currentItem = replaced.captured }
    }

    private fun attach(): SessionCommandCoordinator {
        val coordinator = SessionCommandCoordinator(
            service = mockk<Service>(relaxed = true),
            trackStatsDao = mockk(relaxed = true),
            castCoordinator = castCoordinator,
            userPreferencesRepository = mockk { every { bluetoothPreferences } returns flowOf(BluetoothPreferences()) },
            nowPlaying = mockk(relaxed = true),
            nowPlayingFavorite = nowPlayingFavorite,
            telemetry = mockk(relaxed = true),
            queuePersistence = mockk(relaxed = true),
            queueSourceFeeder = mockk(relaxed = true),
            queueUndo = mockk(relaxed = true),
            headsetKeyMonitor = mockk(relaxed = true),
            inputEventLog = mockk(relaxed = true),
            activeAudioOutput = mockk(relaxed = true),
            crossfadeService = mockk(relaxed = true),
            scope = scope,
        )
        coordinator.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        return coordinator
    }

    private fun SessionCommandCoordinator.pressHeart() =
        handleCustomCommand(Constants.CUSTOM_ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)

    @Test
    fun `the heart is written into the queue item while playback is local`() {
        attach().pressHeart()

        assertTrue(replaced.captured.isFavorite())
    }

    @Test
    fun `the track playing on a Cast device is not replaced`() {
        every { castCoordinator.isCasting } returns true

        attach().pressHeart()

        verify(exactly = 0) { player.replaceMediaItem(any(), any()) }
        assertTrue(nowPlayingFavorite.of(currentItem))
    }

    /** Reading the flag off the item that was never replaced would set the heart a second time. */
    @Test
    fun `a second press on a Cast device takes the heart off again`() {
        every { castCoordinator.isCasting } returns true
        val coordinator = attach()

        coordinator.pressHeart()
        coordinator.pressHeart()

        assertFalse(nowPlayingFavorite.of(currentItem))
    }

    @Test
    fun `the heart set on a Cast device stays with its track`() {
        every { castCoordinator.isCasting } returns true
        attach().pressHeart()

        val next = MediaItem.Builder().setMediaId("8").build()
        every { trackDao.observeFavorite(8L) } returns flowOf(false)
        listener.captured.onMediaItemTransition(next, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        assertFalse(nowPlayingFavorite.of(next))

        listener.captured.onMediaItemTransition(currentItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        assertTrue(nowPlayingFavorite.of(currentItem))
    }

    @Test
    fun `a favourite changed in the library reaches the playing track, and the next press follows it`() {
        val coordinator = attach()

        stored.value = true
        assertTrue(replaced.captured.isFavorite())

        coordinator.pressHeart()
        assertFalse(stored.value)
        assertFalse(nowPlayingFavorite.of(currentItem))
    }

    @Test
    fun `quick presses end on the last one`() {
        val gate = CompletableDeferred<Unit>().also { writesGate = it }
        val coordinator = attach()

        coordinator.pressHeart()
        coordinator.pressHeart()
        coordinator.pressHeart()
        assertTrue(nowPlayingFavorite.of(currentItem))
        gate.complete(Unit)

        assertTrue(stored.value)
        assertTrue(nowPlayingFavorite.of(currentItem))
    }

    @Test
    fun `a heart that was not saved goes back`() {
        writeFailure = SQLiteException("disk full")

        attach().pressHeart()

        assertFalse(nowPlayingFavorite.of(currentItem))
        assertFalse(currentItem.isFavorite())
    }
}
