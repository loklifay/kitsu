package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.service.trim.ReplacedFile
import dev.loklifay.kitsu.domain.service.trim.ReplacedFiles
import dev.loklifay.kitsu.domain.service.trim.TrimPlan
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.fromSource
import dev.loklifay.kitsu.service.session.QueueItems
import dev.loklifay.kitsu.service.sourceGeneration
import dev.loklifay.kitsu.service.sourcePosition
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A trim that replaces a file keeps its path, and ProgressiveMediaSource takes an item with the same URI
 * and cache key as an in-place update, so the player would go on reading the old file.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReplacedFileReloadTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val row = TrackEntity(
        id = TRACK,
        title = "Be a flower",
        artist = "Sati Akura",
        duration = 150_000L,
        filePath = "/music/flower.m4a",
        fileName = "flower.m4a",
        fileSize = 1024L,
        dateModified = 42L,
    )
    private val queue = mutableListOf(item(TRACK), item(OTHER), item(TRACK))
    private val player = mockk<Player>(relaxed = true) {
        every { mediaItemCount } answers { queue.size }
        every { getMediaItemAt(any()) } answers { queue[firstArg()] }
        every { currentMediaItemIndex } returns 2
        every { currentPosition } returns 8_000L
    }
    private val replacedFiles = ReplacedFiles()
    private val silenceBoundaries = mockk<SilenceBoundaries>(relaxed = true)
    private var casting = false

    private fun attach(): ReplacedFileReload {
        val trackDao = mockk<TrackDao> { coEvery { getTrackById(TRACK) } returns row }
        val queueItems = mockk<QueueItems> { every { of(row) } returns item(TRACK) }
        val castCoordinator = mockk<CastCoordinator> { every { isCasting } answers { casting } }
        val reload = ReplacedFileReload(
            trackDao = trackDao,
            queueItems = queueItems,
            silenceBoundaries = silenceBoundaries,
            castCoordinator = castCoordinator,
            replacedFiles = replacedFiles,
            ioDispatcher = dispatcher,
            scope = TestScope(dispatcher),
        )
        reload.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        return reload
    }

    @Test
    fun `every copy of the track is rebuilt under a new cache key and the playing one resumes where the trim put it`() {
        val replaced = slot<MediaItem>()
        every { player.replaceMediaItem(any(), capture(replaced)) } returns Unit

        attach()
        replacedFiles.announce(ReplacedFile(TRACK, firstThreeSecondsCut))

        verify(exactly = 1) { player.replaceMediaItem(0, any()) }
        verify(exactly = 1) { player.replaceMediaItem(2, any()) }
        verify(exactly = 0) { player.replaceMediaItem(1, any()) }
        verify(exactly = 1) { player.seekTo(2, 5_000L) }
        verify(exactly = 1) { silenceBoundaries.forget(TRACK) }
        assertEquals("/music/flower.m4a#42", replaced.captured.localConfiguration?.customCacheKey)
    }

    @Test
    fun `a copy from a long queue's source list keeps its place in it`() {
        queue[2] = item(TRACK).fromSource(position = 700, generation = 3L)
        val replaced = slot<MediaItem>()
        every { player.replaceMediaItem(2, capture(replaced)) } returns Unit

        attach()
        replacedFiles.announce(ReplacedFile(TRACK, firstThreeSecondsCut))

        assertEquals(700, replaced.captured.sourcePosition())
        assertEquals(3L, replaced.captured.sourceGeneration())
    }

    @Test
    fun `while casting the playing copy is left to the receiver`() {
        casting = true

        attach()
        replacedFiles.announce(ReplacedFile(TRACK, firstThreeSecondsCut))

        verify(exactly = 1) { player.replaceMediaItem(0, any()) }
        verify(exactly = 0) { player.replaceMediaItem(2, any()) }
        verify(exactly = 0) { player.seekTo(any(), any()) }
    }

    @Test
    fun `a playing moment that was cut away starts the new file from its beginning`() {
        attach()
        replacedFiles.announce(ReplacedFile(TRACK, TrimPlan.of(DURATION_US, startUs = 10_000_000, endUs = DURATION_US)))

        verify(exactly = 1) { player.seekTo(2, C.TIME_UNSET) }
    }

    /** The playing copy is 8 s in; with the first 3 s gone it resumes at 5 s. */
    private val firstThreeSecondsCut = TrimPlan.of(DURATION_US, startUs = 3_000_000, endUs = DURATION_US)

    private fun item(id: Long) = MediaItem.Builder().setMediaId("$id").setUri("file:///music/$id.m4a").build()

    private companion object {
        const val TRACK = 7L
        const val OTHER = 8L
        const val DURATION_US = 150_000_000L
    }
}
