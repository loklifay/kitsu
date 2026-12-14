package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.session.QueueItems
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** "Autoplay similar" appends only to the queue that ran out, and only while it still stands ended. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class QueueContinuationTest {

    private val scheduler = TestCoroutineScheduler()
    private val player = mockk<Player>(relaxed = true)
    private val trackDao = mockk<TrackDao>()
    private val listener = slot<Player.Listener>()
    private val preferences = MutableStateFlow(PlaybackPreferences(autoPlaySimilar = true))
    private val pool = CompletableDeferred<List<TrackEntity>>()

    private val lastItem = MediaItem.Builder()
        .setMediaId("7")
        .setMediaMetadata(MediaMetadata.Builder().setArtist("Kavinsky").setGenre("Synthwave").build())
        .build()

    private val similar = TrackEntity(
        id = 9,
        title = "Odd Look",
        artist = "Kavinsky",
        genre = "Synthwave",
        duration = 250_000L,
        filePath = "/music/odd-look.mp3",
        fileName = "odd-look.mp3",
        fileSize = 0L,
        dateAdded = 0L,
        dateModified = 0L,
    )

    private fun attach() {
        every { player.addListener(capture(listener)) } returns Unit
        every { player.mediaItemCount } returns 1
        every { player.hasNextMediaItem() } returns false
        every { player.currentMediaItem } returns lastItem
        every { player.playbackState } returns Player.STATE_ENDED
        coEvery { trackDao.getTracksByGenre("Synthwave", any()) } coAnswers { pool.await() }

        val dispatcher = UnconfinedTestDispatcher(scheduler)
        val appended = MediaItem.fromUri("file:///odd-look.mp3")
        QueueContinuation(
            trackDao = trackDao,
            items = mockk<QueueItems> { every { of(any<TrackEntity>()) } returns appended },
            castCoordinator = mockk(relaxed = true),
            userPreferencesRepository = mockk<UserPreferencesRepository> {
                every { playbackPreferences } returns preferences
            },
            scope = TestScope(dispatcher),
            ioDispatcher = dispatcher,
        ).attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        listener.captured.onPlaybackStateChanged(Player.STATE_ENDED)
    }

    @Test
    fun `an ended queue is continued with similar tracks`() {
        attach()

        pool.complete(listOf(similar))
        scheduler.runCurrent()

        verifyOrder {
            player.addMediaItems(any())
            player.seekTo(1, C.TIME_UNSET)
        }
        verify(exactly = 0) { player.play() }
    }

    @Test
    fun `a queue replaced while the pool was read is left alone`() {
        attach()

        listener.captured.onTimelineChanged(mockk<Timeline>(), Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        pool.complete(listOf(similar))
        scheduler.runCurrent()

        verify(exactly = 0) { player.addMediaItems(any()) }
    }

    @Test
    fun `a player that left the end on its own gets nothing appended`() {
        attach()

        every { player.playbackState } returns Player.STATE_READY
        pool.complete(listOf(similar))
        scheduler.runCurrent()

        verify(exactly = 0) { player.addMediaItems(any()) }
    }

    @Test
    fun `turning the setting off while the pool was read appends nothing`() {
        attach()

        preferences.value = PlaybackPreferences(autoPlaySimilar = false)
        pool.complete(listOf(similar))
        scheduler.runCurrent()

        verify(exactly = 0) { player.addMediaItems(any()) }
    }
}
