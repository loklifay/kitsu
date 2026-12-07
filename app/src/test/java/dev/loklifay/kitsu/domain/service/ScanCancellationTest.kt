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
import dev.loklifay.kitsu.data.scanner.MediaStoreScanner
import dev.loklifay.kitsu.data.scanner.ScanRequest
import dev.loklifay.kitsu.data.scanner.ScannedTrackData
import dev.loklifay.kitsu.data.scanner.cue.CueSplitter
import dev.loklifay.kitsu.domain.model.ScanProgress
import dev.loklifay.kitsu.domain.model.isRunning
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A generic catch reporting cancellation as `ScanProgress.Error` would keep the coroutine alive and flood the log. */
class ScanCancellationTest {

    private val mediaStoreScanner = mockk<MediaStoreScanner>(relaxed = true)
    private val fileSystemScanner = mockk<FileSystemScanner>(relaxed = true)
    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val scanner = MediaScannerService(
        mediaStoreScanner = mediaStoreScanner,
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

    @Test
    fun `a cancelled full scan rethrows and leaves the progress idle`() = runTest {
        givenScanningIsCancelled()

        assertTrue(cancellationOf { scanner.scanLibrary(ScanRequest()) })
        assertEquals(ScanProgress.Idle, scanner.scanProgress.value)
    }

    @Test
    fun `a cancelled quick rescan rethrows and leaves the progress idle`() = runTest {
        givenScanningIsCancelled()

        assertTrue(cancellationOf { scanner.quickRescan(ScanRequest()) })
        assertEquals(ScanProgress.Idle, scanner.scanProgress.value)
    }

    /** The worker would otherwise report success, and the settings would keep the full rescan disabled. */
    @Test
    fun `a failed scan rethrows and ends as an error that no longer counts as running`() = runTest {
        every { mediaStoreScanner.estimateTotalCount(any()) } returns 1
        every { mediaStoreScanner.scan(any(), any()) } throws IllegalStateException("disk gone")

        val failed = try {
            scanner.scanLibrary(ScanRequest())
            false
        } catch (_: IllegalStateException) {
            true
        }

        assertTrue(failed)
        val progress = scanner.scanProgress.value
        assertTrue(progress is ScanProgress.Error)
        assertFalse(progress.isRunning)
    }

    @Test
    fun `a single-file add after a cancelled scan still writes and leaves the progress alone`() = runTest {
        scanner.cancelScan()
        val upload = ScannedTrackData(
            title = "Upload",
            artist = "Artist",
            duration = 180_000L,
            filePath = "/music/upload.mp3",
            fileName = "upload.mp3",
            fileSize = 1L,
            folderPath = "/music",
            dateModified = 1L,
        )
        every { fileSystemScanner.scanSingleFile(upload.filePath, any()) } returns upload
        val inserted = mutableListOf<String>()
        // Copied at the call: the scanner clears its pending list afterwards, and mockk keeps the reference.
        coEvery { trackDao.insertAll(any()) } answers {
            inserted += firstArg<List<TrackEntity>>().map { it.filePath }
            listOf(1L)
        }

        assertTrue(scanner.scanSingleFile(upload.filePath, ScanRequest()))
        assertEquals(listOf(upload.filePath), inserted)
        assertEquals(ScanProgress.Idle, scanner.scanProgress.value)
    }

    private fun givenScanningIsCancelled() {
        every { mediaStoreScanner.estimateTotalCount(any()) } returns 1
        every {
            mediaStoreScanner.scan(any(), any())
        } throws CancellationException("Job was cancelled")
    }

    private suspend fun cancellationOf(block: suspend () -> Unit): Boolean = try {
        block()
        false
    } catch (_: CancellationException) {
        true
    }
}
