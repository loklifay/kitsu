package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackSilenceDao
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.scanner.AlbumTagProbe
import dev.loklifay.kitsu.data.scanner.FileSystemScanner
import dev.loklifay.kitsu.data.scanner.MediaStoreScanner
import dev.loklifay.kitsu.data.scanner.ScanRequest
import dev.loklifay.kitsu.data.scanner.ScannedTrackData
import dev.loklifay.kitsu.data.scanner.cue.CueSplitter
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * What a quick rescan may delete. Absence from MediaStore is no reason: it lags behind uploads and
 * calls a whole unmounted volume missing, and ON DELETE CASCADE would take playlists and history along.
 */
class ScanPruneRulesTest {

    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val mediaStoreScanner = mockk<MediaStoreScanner>(relaxed = true)
    private val graphWriter = mockk<LibraryGraphWriter>(relaxed = true)
    private val folderDao = mockk<FolderDao>(relaxed = true)
    private val scanner = MediaScannerService(
        mediaStoreScanner = mediaStoreScanner,
        fileSystemScanner = mockk<FileSystemScanner>(relaxed = true),
        artworkCacheService = mockk<ArtworkCacheService>(relaxed = true),
        trackDao = trackDao,
        trackSilenceDao = mockk<TrackSilenceDao>(relaxed = true),
        albumDao = mockk<AlbumDao>(relaxed = true),
        folderDao = folderDao,
        graphWriter = graphWriter,
        playlistRepository = mockk<PlaylistRepository>(relaxed = true),
        albumTagProbe = mockk<AlbumTagProbe>(relaxed = true),
        cueSplitter = CueSplitter(),
        transactions = ImmediateTransactions,
        fileMutations = FileMutations(),
    )

    private lateinit var musicDir: File
    private lateinit var onDisk: File
    private lateinit var deleted: File

    @BeforeEach
    fun setUp() {
        coEvery { trackDao.deleteByFilePaths(any()) } answers { firstArg<List<String>>().size }
        musicDir = File.createTempFile("kitsu-scan", "").also {
            it.delete()
            it.mkdirs()
        }
        onDisk = File(musicDir, "kept.mp3").also { it.writeText("x") }
        deleted = File(musicDir, "gone.mp3")
    }

    @AfterEach
    fun tearDown() {
        musicDir.deleteRecursively()
    }

    private fun scannedTrack(file: File) = ScannedTrackData(
        title = file.nameWithoutExtension,
        artist = "Kavinsky",
        duration = 200_000L,
        filePath = file.absolutePath,
        fileName = file.name,
        fileSize = 1L,
        folderPath = musicDir.absolutePath,
        dateModified = 0L,
    )

    @Test
    fun `a track MediaStore no longer lists stays as long as its file is there`() = runTest {
        coEvery { trackDao.getAllFilePaths() } returns listOf(onDisk.absolutePath)
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        val result = scanner.quickRescan(ScanRequest())

        coVerify(exactly = 0) { trackDao.deleteByFilePaths(any()) }
        assertEquals(0, result.tracksRemoved)
    }

    @Test
    fun `a track whose file was deleted goes, and does not come straight back`() = runTest {
        coEvery { trackDao.getAllFilePaths() } returns listOf(deleted.absolutePath)
        // MediaStore lags behind a file-manager deletion and still lists the track.
        coEvery { mediaStoreScanner.scan(any(), any()) } returns
            listOf(scannedTrack(deleted))

        val result = scanner.quickRescan(ScanRequest())

        coVerify(exactly = 1) { trackDao.deleteByFilePaths(listOf(deleted.absolutePath)) }
        coVerify(exactly = 0) { trackDao.insertAll(any()) }
        assertEquals(1, result.tracksRemoved)
    }

    @Test
    fun `a whole missing folder is treated as unmounted rather than deleted`() = runTest {
        val onGoneVolume = File(musicDir, "sdcard/album/track.mp3").absolutePath
        coEvery { trackDao.getAllFilePaths() } returns listOf(onGoneVolume)
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        scanner.quickRescan(ScanRequest())

        coVerify(exactly = 0) { trackDao.deleteByFilePaths(any()) }
    }

    @Test
    fun `a track the duration filter no longer admits is dropped by its row, not its path`() = runTest {
        coEvery { trackDao.getAllFilePaths() } returns listOf(onDisk.absolutePath, onDisk.absolutePath)
        coEvery { trackDao.getIdsOutsideDurationRange(any(), any()) } returns listOf(SHORT_CUE_TRACK_ID)
        coEvery { trackDao.deleteOutsideDurationRange(listOf(SHORT_CUE_TRACK_ID), any(), any()) } returns 1
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        val result = scanner.quickRescan(ScanRequest())

        coVerify(exactly = 0) { trackDao.deleteByFilePaths(any()) }
        coVerify(exactly = 1) { trackDao.deleteOutsideDurationRange(listOf(SHORT_CUE_TRACK_ID), any(), any()) }
        assertEquals(1, result.tracksRemoved)
    }

    @Test
    fun `a track inside an excluded folder goes`() = runTest {
        coEvery { trackDao.getAllFilePaths() } returns listOf(onDisk.absolutePath)
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        val request = ScanRequest(excludedPaths = setOf(musicDir.absolutePath))
        val result = scanner.quickRescan(request)

        coVerify(exactly = 1) { trackDao.deleteByFilePaths(listOf(onDisk.absolutePath)) }
        assertEquals(1, result.tracksRemoved)
    }

    @Test
    fun `excluding a folder does not take the sibling whose name merely starts the same`() = runTest {
        coEvery { trackDao.getAllFilePaths() } returns listOf(onDisk.absolutePath)
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        val request = ScanRequest(excludedPaths = setOf("${musicDir.absolutePath}Videos"))
        val result = scanner.quickRescan(request)

        coVerify(exactly = 0) { trackDao.deleteByFilePaths(any()) }
        assertEquals(0, result.tracksRemoved)
    }

    @Test
    fun `the path list is read once, not once per reason to prune`() = runTest {
        coEvery { trackDao.getAllFilePaths() } returns listOf(onDisk.absolutePath)
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        scanner.quickRescan(ScanRequest())

        coVerify(exactly = 1) { trackDao.getAllFilePaths() }
    }

    @Test
    fun `a track in a dot folder goes once hidden folders are no longer scanned`() = runTest {
        val hidden = File(musicDir, ".stash").also { it.mkdirs() }
        val inHidden = File(hidden, "intro.mp3").also { it.writeText("x") }
        coEvery { trackDao.getAllFilePaths() } returns listOf(onDisk.absolutePath, inHidden.absolutePath)
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        val result = scanner.quickRescan(ScanRequest(scanHiddenFolders = false))

        coVerify(exactly = 1) { trackDao.deleteByFilePaths(listOf(inHidden.absolutePath)) }
        assertEquals(1, result.tracksRemoved)
    }

    @Test
    fun `a track in a folder a hidden-folder rule names goes`() = runTest {
        val podcasts = File(musicDir, "Podcasts").also { it.mkdirs() }
        val episode = File(podcasts, "episode.mp3").also { it.writeText("x") }
        coEvery { trackDao.getAllFilePaths() } returns listOf(onDisk.absolutePath, episode.absolutePath)
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        val result = scanner.quickRescan(ScanRequest(hiddenFolderPatterns = listOf("podcasts?")))

        coVerify(exactly = 1) { trackDao.deleteByFilePaths(listOf(episode.absolutePath)) }
        assertEquals(1, result.tracksRemoved)
    }

    @Test
    fun `a track outside the walked folders goes when MediaStore is not scanned`() = runTest {
        val chosen = File(musicDir, "Chosen").also { it.mkdirs() }
        val inside = File(chosen, "kept.mp3").also { it.writeText("x") }
        coEvery { trackDao.getAllFilePaths() } returns listOf(onDisk.absolutePath, inside.absolutePath)

        val request = ScanRequest(customFolderPaths = listOf(chosen.absolutePath), scanMediaStore = false)
        val result = scanner.quickRescan(request)

        coVerify(exactly = 1) { trackDao.deleteByFilePaths(listOf(onDisk.absolutePath)) }
        assertEquals(1, result.tracksRemoved)
    }

    @Test
    fun `albums, artists and folders are recounted after a prune, and only then`() = runTest {
        coEvery { trackDao.getAllFilePaths() } returns listOf(onDisk.absolutePath)
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        scanner.quickRescan(ScanRequest())
        coVerify(exactly = 0) { graphWriter.onTracksRemoved() }

        scanner.quickRescan(ScanRequest(excludedPaths = setOf(musicDir.absolutePath)))
        coVerify(exactly = 1) { graphWriter.onTracksRemoved() }
    }

    @Test
    fun `a folder's excluded mark follows the settings both ways`() = runTest {
        val podcasts = File(musicDir, "Podcasts").absolutePath
        coEvery { folderDao.getAllOnce() } returns listOf(
            FolderEntity(id = 1, path = musicDir.absolutePath, name = "music", isExcluded = true),
            FolderEntity(id = 2, path = podcasts, name = "Podcasts"),
        )
        coEvery { mediaStoreScanner.scan(any(), any()) } returns emptyList()

        scanner.quickRescan(ScanRequest(excludedPaths = setOf(podcasts)))

        coVerify(exactly = 1) { folderDao.setExcluded(1, false) }
        coVerify(exactly = 1) { folderDao.setExcluded(2, true) }
    }

    private companion object {
        const val SHORT_CUE_TRACK_ID = 7L
    }
}
