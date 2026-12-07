package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.ScanFingerprint
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackSilenceDao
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
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Energy saving makes the artwork cache "ram", so a track scanned then has no `artwork_uri`; a full scan retries. */
class ScanArtworkRetryTest {

    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val artworkCacheService = mockk<ArtworkCacheService>(relaxed = true)
    private val mediaStoreScanner = mockk<MediaStoreScanner>(relaxed = true)
    private val fileSystemScanner = mockk<FileSystemScanner>(relaxed = true)
    private val albumDao = mockk<AlbumDao>(relaxed = true)
    private val scanner = MediaScannerService(
        mediaStoreScanner = mediaStoreScanner,
        fileSystemScanner = fileSystemScanner,
        artworkCacheService = artworkCacheService,
        trackDao = trackDao,
        trackSilenceDao = mockk<TrackSilenceDao>(relaxed = true),
        albumDao = albumDao,
        folderDao = mockk<FolderDao>(relaxed = true),
        graphWriter = mockk<LibraryGraphWriter>(relaxed = true),
        playlistRepository = mockk<PlaylistRepository>(relaxed = true),
        albumTagProbe = mockk<AlbumTagProbe>(relaxed = true),
        cueSplitter = CueSplitter(),
        transactions = ImmediateTransactions,
        fileMutations = FileMutations(),
    )

    private val scanned = ScannedTrackData(
        title = "Nightcall",
        artist = "Kavinsky",
        duration = 258_000L,
        filePath = FILE_PATH,
        fileName = "track.mp3",
        fileSize = 1024L,
        folderPath = FOLDER,
        dateModified = MODIFIED_AT,
    )

    @BeforeEach
    fun setUp() {
        every { mediaStoreScanner.estimateTotalCount(any()) } returns 1
        every { mediaStoreScanner.scan(any(), any()) } returns listOf(scanned)
        coEvery { trackDao.getAllFilePaths() } returns listOf(FILE_PATH)
    }

    /** The library already holds this file, unchanged since it was scanned. */
    private fun givenStoredTrack(artworkUri: String?, filePath: String = FILE_PATH) {
        coEvery { trackDao.getScanFingerprints() } returns listOf(
            ScanFingerprint(
                filePath = filePath,
                dateModified = MODIFIED_AT,
                artworkMissing = artworkUri == null,
                albumId = ALBUM_ID,
            ),
        )
    }

    @Test
    fun `an unchanged track that has no cover is asked for one again`() = runTest {
        givenStoredTrack(artworkUri = null)
        every { artworkCacheService.extractAndCache(FILE_PATH) } returns CACHED_URI

        scanner.scanLibrary(ScanRequest())

        coVerify(exactly = 1) { trackDao.updateArtworkUriByPath(FILE_PATH, CACHED_URI) }
        // The row is otherwise untouched: nothing about the file changed.
        coVerify(exactly = 0) { trackDao.updateAll(any()) }
        coVerify(exactly = 0) { trackDao.insertAll(any()) }
    }

    @Test
    fun `a cover that still cannot be cached leaves the row as it is`() = runTest {
        givenStoredTrack(artworkUri = null)
        every { artworkCacheService.extractAndCache(FILE_PATH) } returns null

        scanner.scanLibrary(ScanRequest())

        coVerify(exactly = 0) { trackDao.updateArtworkUriByPath(any(), any()) }
        coVerify(exactly = 0) { trackDao.updateAll(any()) }
    }

    @Test
    fun `a track that already has a cover is not read again`() = runTest {
        givenStoredTrack(artworkUri = CACHED_URI)

        scanner.scanLibrary(ScanRequest())

        coVerify(exactly = 0) { artworkCacheService.extractAndCache(any()) }
        coVerify(exactly = 0) { trackDao.updateArtworkUriByPath(any(), any()) }
    }

    @Test
    fun `an unchanged file the folder walk left unopened is asked for its cover from its row`() = runTest {
        every { mediaStoreScanner.scan(any(), any()) } returns emptyList()
        givenStoredTrack(artworkUri = null, filePath = FOLDER_FILE_PATH)
        every {
            fileSystemScanner.scan(any(), any(), any(), any(), any(), any())
        } returns FolderScan(tracks = emptyList(), unchangedPaths = listOf(FOLDER_FILE_PATH))
        every { artworkCacheService.extractAndCache(FOLDER_FILE_PATH) } returns CACHED_URI

        scanner.scanLibrary(ScanRequest(customFolderPaths = listOf(FOLDER)))

        coVerify(exactly = 1) { trackDao.updateArtworkUriByPath(FOLDER_FILE_PATH, CACHED_URI) }
        coVerify(exactly = 1) { albumDao.updateArtworkIfMissing(ALBUM_ID, CACHED_URI) }
        coVerify(exactly = 0) { trackDao.updateAll(any()) }
    }

    private companion object {
        /** A folder that does not exist, so the prune reads the row as being on an unmounted card. */
        const val FOLDER = "/storage/emulated/0/NoSuchMusicFolder"
        const val FILE_PATH = "$FOLDER/track.mp3"
        const val FOLDER_FILE_PATH = "$FOLDER/only-on-disk.flac"
        const val ALBUM_ID = 7L
        const val MODIFIED_AT = 1_700_000_000_000L
        const val CACHED_URI = "file:///data/cache/artwork/abc.webp"
    }
}
