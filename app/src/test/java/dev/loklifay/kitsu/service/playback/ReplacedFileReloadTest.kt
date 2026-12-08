package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.domain.service.RelocatedFiles
import dev.loklifay.kitsu.domain.service.Relocation
import dev.loklifay.kitsu.domain.service.trim.ReplacedFile
import dev.loklifay.kitsu.domain.service.trim.ReplacedFiles
import dev.loklifay.kitsu.domain.service.trim.TrimPlan
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaUri
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.fromSource
import dev.loklifay.kitsu.service.session.QueueItems
import dev.loklifay.kitsu.service.sourceGeneration
import dev.loklifay.kitsu.service.sourcePosition
import dev.loklifay.kitsu.util.Constants
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.io.File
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
    private val relocatedFiles = RelocatedFiles()
    private val silenceBoundaries = mockk<SilenceBoundaries>(relaxed = true)
    private var casting = false
    private val moved = mutableMapOf<Long, TrackEntity>()

    private fun attach(): ReplacedFileReload {
        val trackDao = mockk<TrackDao> {
            coEvery { getTrackById(TRACK) } returns row
            coEvery { getTracksByIds(any()) } answers { firstArg<List<Long>>().mapNotNull(moved::get) }
            coEvery { getTrackMap(any()) } coAnswers { callOriginal() }
            coEvery { getTracksIn(any()) } coAnswers { callOriginal() }
        }
        val queueItems = mockk<QueueItems> {
            every { of(row) } returns item(TRACK)
            every { of(match<TrackEntity> { it.id in moved }) } answers {
                firstArg<TrackEntity>().toDomain().toMediaItem("")
            }
        }
        val castCoordinator = mockk<CastCoordinator> { every { isCasting } answers { casting } }
        val reload = ReplacedFileReload(
            trackDao = trackDao,
            queueItems = queueItems,
            silenceBoundaries = silenceBoundaries,
            castCoordinator = castCoordinator,
            replacedFiles = replacedFiles,
            relocatedFiles = relocatedFiles,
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

    @Test
    fun `a renamed track waiting in the queue plays from its new path and keeps its place in the source list`() {
        queue[1] = item(OTHER).fromSource(position = 41, generation = 2L)
        moved[OTHER] = rowAt(OTHER, File(MUSIC, "Renamed.m4a"))
        val replaced = slot<MediaItem>()
        every { player.replaceMediaItem(1, capture(replaced)) } returns Unit

        attach()
        relocatedFiles.announce(Relocation.Tracks(setOf(OTHER)))

        verify(exactly = 0) { player.replaceMediaItem(0, any()) }
        verify(exactly = 0) { player.replaceMediaItem(2, any()) }
        verify(exactly = 0) { player.seekTo(any(), any()) }
        assertEquals(File(MUSIC, "Renamed.m4a").path.toMediaUri(), replaced.captured.localConfiguration?.uri)
        assertEquals(File(MUSIC, "Renamed.m4a").path, replaced.captured.filePath())
        assertEquals(41, replaced.captured.sourcePosition())
        assertEquals(2L, replaced.captured.sourceGeneration())
    }

    @Test
    fun `a renamed folder moves every queued track inside it, and the playing one goes on where it was`() {
        val from = File(MUSIC, "Album")
        val to = File(MUSIC, "Album (2004)")
        queue[0] = itemAt(TRACK, File(from, "a.m4a"))
        queue[1] = itemAt(OTHER, File(MUSIC, "Album 2/b.m4a"))
        queue[2] = itemAt(THIRD, File(from, "c.m4a"))
        moved[TRACK] = rowAt(TRACK, File(to, "a.m4a"))
        moved[THIRD] = rowAt(THIRD, File(to, "c.m4a"))
        val replaced = mutableMapOf<Int, MediaItem>()
        every { player.replaceMediaItem(any(), any()) } answers { replaced[firstArg()] = secondArg() }

        attach()
        relocatedFiles.announce(Relocation.Folder(from.path, to.path))

        assertEquals(setOf(0, 2), replaced.keys)
        assertEquals(File(to, "a.m4a").path, replaced.getValue(0).filePath())
        assertEquals(File(to, "c.m4a").path, replaced.getValue(2).filePath())
        verify(exactly = 1) { player.seekTo(2, 8_000L) }
    }

    @Test
    fun `while casting a moved playing track is left to the receiver`() {
        casting = true
        queue[2] = itemAt(THIRD, File(MUSIC, "c.m4a"))
        moved[THIRD] = rowAt(THIRD, File(MUSIC, "C.m4a"))

        attach()
        relocatedFiles.announce(Relocation.Tracks(setOf(THIRD)))

        verify(exactly = 0) { player.replaceMediaItem(any(), any()) }
        verify(exactly = 0) { player.seekTo(any(), any()) }
    }

    private fun rowAt(id: Long, file: File) = row.copy(id = id, filePath = file.path, fileName = file.name)

    private fun itemAt(id: Long, file: File) = rowAt(id, file).toDomain().toMediaItem("")

    private fun MediaItem.filePath() = mediaMetadata.extras?.getString(Constants.EXTRA_FILE_PATH)

    /** The playing copy is 8 s in; with the first 3 s gone it resumes at 5 s. */
    private val firstThreeSecondsCut = TrimPlan.of(DURATION_US, startUs = 3_000_000, endUs = DURATION_US)

    private fun item(id: Long) = MediaItem.Builder().setMediaId("$id").setUri("file:///music/$id.m4a").build()

    private companion object {
        const val TRACK = 7L
        const val OTHER = 8L
        const val THIRD = 9L
        val MUSIC = File("/music")
        const val DURATION_US = 150_000_000L
    }
}
