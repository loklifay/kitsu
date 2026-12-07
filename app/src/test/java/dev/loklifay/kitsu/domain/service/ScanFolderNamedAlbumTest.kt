package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.ScanFingerprint
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackSilenceDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.scanner.AlbumTag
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
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * MediaStore reports a file's folder as its album when the file has no album tag. A scan that writes
 * such a row asks the file first, so an untagged folder does not turn into an album.
 */
class ScanFolderNamedAlbumTest {

    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val mediaStoreScanner = mockk<MediaStoreScanner>(relaxed = true)
    private val graphWriter = mockk<LibraryGraphWriter>(relaxed = true)
    private val albumTagProbe = mockk<AlbumTagProbe>()
    private val scanner = MediaScannerService(
        mediaStoreScanner = mediaStoreScanner,
        fileSystemScanner = mockk<FileSystemScanner>(relaxed = true),
        artworkCacheService = mockk<ArtworkCacheService>(relaxed = true),
        trackDao = trackDao,
        trackSilenceDao = mockk<TrackSilenceDao>(relaxed = true),
        albumDao = mockk<AlbumDao>(relaxed = true),
        folderDao = mockk<FolderDao>(relaxed = true),
        graphWriter = graphWriter,
        playlistRepository = mockk<PlaylistRepository>(relaxed = true),
        albumTagProbe = albumTagProbe,
        cueSplitter = CueSplitter(),
        transactions = ImmediateTransactions,
        fileMutations = FileMutations(),
    )

    /** Copied out on the call: the scan clears the list it hands over once it is written. */
    private val written = mutableListOf<TrackEntity>()

    @BeforeEach
    fun setUp() {
        every { mediaStoreScanner.scan(any(), any()) } returns listOf(scanned())
        coEvery { trackDao.getScanFingerprints() } returns emptyList()
        coEvery { trackDao.insertAll(any()) } answers {
            written += firstArg<List<TrackEntity>>()
            listOf(1L)
        }
    }

    @Test
    fun `a new file without an album tag is written without an album`() = runTest {
        every { albumTagProbe.read(FILE_PATH) } returns AlbumTag.Absent

        scanner.scanLibrary(ScanRequest())

        assertNull(written.single().album)
        coVerify(exactly = 0) { graphWriter.getOrCreateAlbum(any(), any(), any()) }
    }

    @Test
    fun `a new file whose tag really names its folder keeps that album`() = runTest {
        every { albumTagProbe.read(FILE_PATH) } returns AlbumTag.Present(FOLDER_NAME)

        scanner.scanLibrary(ScanRequest())

        assertEquals(FOLDER_NAME, written.single().album)
        coVerify(exactly = 1) { graphWriter.getOrCreateAlbum(match { it.name == FOLDER_NAME }, any(), any()) }
    }

    @Test
    fun `a file that cannot be read keeps what MediaStore said`() = runTest {
        every { albumTagProbe.read(FILE_PATH) } returns AlbumTag.Unreadable

        scanner.scanLibrary(ScanRequest())

        assertEquals(FOLDER_NAME, written.single().album)
    }

    @Test
    fun `an unchanged file is neither opened nor given an album`() = runTest {
        coEvery { trackDao.getScanFingerprints() } returns listOf(
            ScanFingerprint(filePath = FILE_PATH, dateModified = MODIFIED_AT, artworkMissing = false, albumId = null),
        )

        scanner.scanLibrary(ScanRequest())

        verify(exactly = 0) { albumTagProbe.read(any()) }
        coVerify(exactly = 0) { graphWriter.getOrCreateAlbum(any(), any(), any()) }
    }

    private fun scanned() = ScannedTrackData(
        title = "Armageddon",
        artist = "",
        album = FOLDER_NAME,
        duration = 180_000L,
        filePath = FILE_PATH,
        fileName = "Armageddon.m4a",
        fileSize = 1024L,
        folderPath = FOLDER,
        dateModified = MODIFIED_AT,
        albumMayBeFolderName = true,
    )

    private companion object {
        const val FOLDER_NAME = "Новая музыка (4)"
        const val FOLDER = "/storage/emulated/0/NoSuchMusicFolder/$FOLDER_NAME"
        const val FILE_PATH = "$FOLDER/Armageddon.m4a"
        const val MODIFIED_AT = 1_700_000_000_000L
    }
}
