package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.RetagOrigin
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.ScanFingerprint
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
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** A file changed on disk may hold different audio, so silence found in the old audio is dropped with its tags. */
class ScanChangeDetectionTest {

    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val trackSilenceDao = mockk<TrackSilenceDao>(relaxed = true)
    private val mediaStoreScanner = mockk<MediaStoreScanner>(relaxed = true)
    private val fileSystemScanner = mockk<FileSystemScanner>(relaxed = true)
    private val scanner = MediaScannerService(
        mediaStoreScanner = mediaStoreScanner,
        fileSystemScanner = fileSystemScanner,
        artworkCacheService = mockk<ArtworkCacheService>(relaxed = true),
        trackDao = trackDao,
        trackSilenceDao = trackSilenceDao,
        albumDao = mockk<AlbumDao>(relaxed = true),
        folderDao = mockk<FolderDao>(relaxed = true),
        graphWriter = mockk<LibraryGraphWriter>(relaxed = true) {
            coEvery { originOf(any()) } returns RetagOrigin()
        },
        playlistRepository = mockk<PlaylistRepository>(relaxed = true),
        albumTagProbe = mockk<AlbumTagProbe>(relaxed = true),
        cueSplitter = CueSplitter(),
        transactions = ImmediateTransactions,
        fileMutations = FileMutations(),
    )

    @BeforeEach
    fun setUp() {
        every { mediaStoreScanner.scan(any(), any()) } returns emptyList()
        every {
            fileSystemScanner.scan(any(), any(), any(), any(), any(), any())
        } returns FolderScan(tracks = emptyList(), unchangedPaths = emptyList())
        coEvery { trackDao.getScanFingerprints() } returns listOf(
            ScanFingerprint(
                filePath = FILE_PATH,
                dateModified = MODIFIED_AT,
                artworkMissing = false,
                albumId = null,
                id = TRACK_ID,
            ),
        )
        coEvery { trackDao.getTracksByIds(listOf(TRACK_ID)) } returns listOf(row(dateModified = MODIFIED_AT))
    }

    @Test
    fun `the folder walk is told when the library last read each file`() = runTest {
        scanner.scanLibrary(ScanRequest(customFolderPaths = listOf(FOLDER)))

        verify {
            fileSystemScanner.scan(
                folderPaths = any(),
                scope = any(),
                allowedExtensions = any(),
                existingPaths = any(),
                storedModifiedAt = mapOf(FILE_PATH to MODIFIED_AT),
                stop = any(),
            )
        }
    }

    @Test
    fun `a forced scan has the folder walk open every file again`() = runTest {
        scanner.scanLibrary(ScanRequest(customFolderPaths = listOf(FOLDER), forceUpdateMetadata = true))

        verify {
            fileSystemScanner.scan(
                folderPaths = any(),
                scope = any(),
                allowedExtensions = any(),
                existingPaths = any(),
                storedModifiedAt = emptyMap(),
                stop = any(),
            )
        }
    }

    @Test
    fun `a file changed on disk loses the silence found in its old audio`() = runTest {
        every { mediaStoreScanner.scan(any(), any()) } returns
            listOf(scanned(dateModified = MODIFIED_AT + 60_000L))

        scanner.scanLibrary(ScanRequest())

        coVerify(exactly = 1) { trackSilenceDao.deleteByFilePaths(listOf(FILE_PATH)) }
    }

    @Test
    fun `a forced rescan of an unchanged file keeps its silence`() = runTest {
        every { mediaStoreScanner.scan(any(), any()) } returns
            listOf(scanned(dateModified = MODIFIED_AT))

        scanner.scanLibrary(ScanRequest(forceUpdateMetadata = true))

        coVerify(exactly = 1) { trackDao.updateAll(any()) }
        coVerify(exactly = 0) { trackSilenceDao.deleteByFilePaths(any()) }
    }

    @Test
    fun `a forced rescan keeps the milliseconds Kitsu wrote over the second MediaStore holds`() = runTest {
        val rewrittenAt = MODIFIED_AT + 734L
        coEvery { trackDao.getScanFingerprints() } returns listOf(
            ScanFingerprint(
                filePath = FILE_PATH,
                dateModified = rewrittenAt,
                artworkMissing = false,
                albumId = null,
                id = TRACK_ID,
            ),
        )
        coEvery { trackDao.getTracksByIds(listOf(TRACK_ID)) } returns listOf(row(dateModified = rewrittenAt))
        every { mediaStoreScanner.scan(any(), any()) } returns listOf(scanned(dateModified = MODIFIED_AT))
        // The scanner clears the list it hands over, so the dates are copied out as it is written.
        val writtenDates = mutableListOf<Long>()
        coEvery { trackDao.updateAll(any()) } answers {
            writtenDates += firstArg<List<TrackEntity>>().map { it.dateModified }
        }

        scanner.scanLibrary(ScanRequest(forceUpdateMetadata = true))

        assertEquals(listOf(rewrittenAt), writtenDates)
        coVerify(exactly = 0) { trackSilenceDao.deleteByFilePaths(any()) }
    }

    private fun row(dateModified: Long) = TrackEntity(
        id = TRACK_ID,
        title = "Nightcall",
        artist = "Kavinsky",
        duration = 258_000L,
        filePath = FILE_PATH,
        fileName = "track.mp3",
        fileSize = 1024L,
        dateModified = dateModified,
    )

    private fun scanned(dateModified: Long) = ScannedTrackData(
        title = "Nightcall",
        artist = "Kavinsky",
        duration = 258_000L,
        filePath = FILE_PATH,
        fileName = "track.mp3",
        fileSize = 1024L,
        folderPath = FOLDER,
        dateModified = dateModified,
    )

    private companion object {
        /** A folder that does not exist, so the prune reads the row as being on an unmounted card. */
        const val FOLDER = "/storage/emulated/0/NoSuchMusicFolder"
        const val FILE_PATH = "$FOLDER/track.mp3"
        const val MODIFIED_AT = 1_700_000_000_000L
        const val TRACK_ID = 1L
    }
}
