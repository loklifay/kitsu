package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackSilenceDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.scanner.AlbumTagProbe
import dev.loklifay.kitsu.data.scanner.FileSystemScanner
import dev.loklifay.kitsu.data.scanner.FolderScan
import dev.loklifay.kitsu.data.scanner.MediaStoreScanner
import dev.loklifay.kitsu.data.scanner.ScanRequest
import dev.loklifay.kitsu.data.scanner.ScannedTrackData
import dev.loklifay.kitsu.data.scanner.cue.CueSplitter
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** In folder-list modes a quick rescan must still find a freshly dropped file without opening every known one. */
class QuickRescanFoldersTest {

    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val fileSystemScanner = mockk<FileSystemScanner>(relaxed = true)
    private val scanner = MediaScannerService(
        mediaStoreScanner = mockk<MediaStoreScanner>(relaxed = true),
        fileSystemScanner = fileSystemScanner,
        artworkCacheService = mockk<ArtworkCacheService>(relaxed = true),
        trackDao = trackDao,
        trackSilenceDao = mockk<TrackSilenceDao>(relaxed = true),
        albumDao = mockk<AlbumDao>(relaxed = true),
        folderDao = mockk<FolderDao>(relaxed = true),
        graphWriter = mockk<LibraryGraphWriter>(relaxed = true),
        playlistRepository = mockk<PlaylistRepository>(relaxed = true),
        albumTagProbe = mockk<AlbumTagProbe>(relaxed = true),
        cueSplitter = CueSplitter(),
        transactions = ImmediateTransactions,
        fileMutations = FileMutations(),
    )

    private val inserted = mutableListOf<String>()
    private lateinit var musicDir: File
    private lateinit var known: File
    private lateinit var downloaded: File

    @BeforeEach
    fun setUp() {
        musicDir = File.createTempFile("kitsu-quick", "").also {
            it.delete()
            it.mkdirs()
        }
        known = File(musicDir, "known.mp3").also { it.writeText("x") }
        downloaded = File(musicDir, "downloaded.mp3").also { it.writeText("x") }
        coEvery { trackDao.getAllFilePaths() } returns listOf(known.absolutePath)
        coEvery { trackDao.getByFilePath(any()) } returns null
        // The scanner clears the batch after the call, so it is read while the call happens.
        coEvery { trackDao.insertAll(any()) } answers {
            val rows = firstArg<List<TrackEntity>>()
            inserted += rows.map { it.filePath }
            rows.map { 1L }
        }
    }

    @AfterEach
    fun tearDown() {
        musicDir.deleteRecursively()
    }

    @Test
    fun `a file dropped into a walked folder is added`() = runTest {
        every { fileSystemScanner.scan(any(), any(), any(), any(), any(), any()) } returns
            FolderScan(tracks = listOf(scannedTrack(downloaded)), unchangedPaths = emptyList())

        scanner.quickRescan(folderRequest())

        assertEquals(listOf(downloaded.absolutePath), inserted)
    }

    @Test
    fun `the walk skips every file the library already holds`() = runTest {
        scanner.quickRescan(folderRequest())

        verify {
            fileSystemScanner.scan(
                folderPaths = listOf(musicDir.absolutePath),
                scope = any(),
                allowedExtensions = any(),
                existingPaths = match { known.absolutePath in it },
                storedModifiedAt = any(),
                stop = any(),
            )
        }
    }

    @Test
    fun `reading MediaStore alone walks nothing`() = runTest {
        scanner.quickRescan(ScanRequest())

        verify(exactly = 0) { fileSystemScanner.scan(any(), any(), any(), any(), any(), any()) }
    }

    private fun folderRequest() = ScanRequest(customFolderPaths = listOf(musicDir.absolutePath), scanMediaStore = false)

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
}
