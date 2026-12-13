package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.scanner.AlbumTagProbe
import dev.loklifay.kitsu.data.scanner.FileSystemScanner
import dev.loklifay.kitsu.data.scanner.MediaStoreScanner
import dev.loklifay.kitsu.data.scanner.ScanRequest
import dev.loklifay.kitsu.data.scanner.ScannedTrackData
import dev.loklifay.kitsu.data.scanner.cue.CueSplitter
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coJustRun
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The library straddles two chunk boundaries, where a track would go missing. Paths sit in a missing directory so the
 * prune keeps the rows: a vanished parent reads as an unmounted card.
 */
@RunWith(RobolectricTestRunner::class)
class ScanBatchWriteTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var mediaStoreScanner: MediaStoreScanner
    private lateinit var scanner: MediaScannerService
    private val artworkCacheService = mockk<ArtworkCacheService> {
        every { extractAndCache(any()) } returns null
        coJustRun { deleteUnreferenced() }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-scan", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        mediaStoreScanner = mockk()
        scanner = MediaScannerService(
            mediaStoreScanner = mediaStoreScanner,
            fileSystemScanner = mockk<FileSystemScanner>(relaxed = true),
            artworkCacheService = artworkCacheService,
            trackDao = database.trackDao(),
            trackSilenceDao = database.trackSilenceDao(),
            albumDao = database.albumDao(),
            folderDao = database.folderDao(),
            graphWriter = LibraryGraphWriter(
                trackDao = database.trackDao(),
                albumDao = database.albumDao(),
                artistDao = database.artistDao(),
                folderDao = database.folderDao(),
                playlistDao = database.playlistDao(),
                preferences = scannerPreferences(),
                transactions = RoomTransactionRunner(database),
            ),
            playlistRepository = mockk<PlaylistRepository>(relaxed = true),
            albumTagProbe = mockk<AlbumTagProbe>(relaxed = true),
            cueSplitter = CueSplitter(),
            transactions = RoomTransactionRunner(database),
            fileMutations = FileMutations(),
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a library longer than one write chunk lands whole`() = runTest {
        val library = (1..LIBRARY_SIZE).map { track(it) }
        givenMediaStoreHolds(library)

        val result = scanner.scanLibrary(ScanRequest())

        assertEquals(LIBRARY_SIZE, result.tracksAdded)
        assertEquals(LIBRARY_SIZE, database.trackDao().getTrackCount().first())
    }

    @Test
    fun `scanning an unchanged library twice adds and updates nothing`() = runTest {
        val library = (1..LIBRARY_SIZE).map { track(it) }
        givenMediaStoreHolds(library)
        scanner.scanLibrary(ScanRequest())

        val second = scanner.scanLibrary(ScanRequest())

        assertEquals(0, second.tracksAdded)
        assertEquals(0, second.tracksUpdated)
        assertEquals(LIBRARY_SIZE, database.trackDao().getTrackCount().first())
    }

    @Test
    fun `a track whose file changed is rewritten and keeps its play count`() = runTest {
        givenMediaStoreHolds(listOf(track(1)))
        scanner.scanLibrary(ScanRequest())
        val trackId = requireNotNull(database.trackDao().getByFilePath(path(1))).id
        database.trackStatsDao().incrementPlayCount(trackId, timestamp = 42L)

        givenMediaStoreHolds(listOf(track(1).copy(title = "Retagged", dateModified = MODIFIED_AT + 1_000L)))
        val result = scanner.scanLibrary(ScanRequest())

        assertEquals(1, result.tracksUpdated)
        val stored = requireNotNull(database.trackDao().getByFilePath(path(1)))
        assertEquals("Retagged", stored.title)
        assertEquals(1, database.trackStatsDao().getByTrackId(trackId)?.playCount)
    }

    @Test
    fun `an artist dropped from the only credit that named them is gone after the rescan`() = runTest {
        givenMediaStoreHolds(listOf(track(1).copy(artist = "Kavinsky feat. Lovefoxxx")))
        scanner.scanLibrary(ScanRequest())
        assertEquals(1, database.artistDao().getByName("Lovefoxxx")?.trackCount)

        givenMediaStoreHolds(listOf(track(1).copy(artist = "Kavinsky", dateModified = MODIFIED_AT + 1_000L)))
        scanner.scanLibrary(ScanRequest())

        assertNull(database.artistDao().getByName("Lovefoxxx"))
        assertEquals(1, database.artistDao().getByName("Kavinsky")?.trackCount)
    }

    @Test
    fun `an artist dropped from one of two credits is recounted`() = runTest {
        val featured = track(1).copy(artist = "Kavinsky feat. Lovefoxxx")
        val other = track(2).copy(artist = "Lovefoxxx")
        givenMediaStoreHolds(listOf(featured, other))
        scanner.scanLibrary(ScanRequest())
        assertEquals(2, database.artistDao().getByName("Lovefoxxx")?.trackCount)

        // MediaStore omits the other track, so nothing else in this scan names the artist.
        givenMediaStoreHolds(listOf(featured.copy(artist = "Kavinsky", dateModified = MODIFIED_AT + 1_000L)))
        scanner.scanLibrary(ScanRequest())

        assertEquals(1, database.artistDao().getByName("Lovefoxxx")?.trackCount)
    }

    @Test
    fun `a favourite set while the scan reads the file survives the rewrite`() = runTest {
        givenMediaStoreHolds(listOf(track(1)))
        scanner.scanLibrary(ScanRequest())
        val trackId = requireNotNull(database.trackDao().getByFilePath(path(1))).id
        givenWhileReading { database.trackDao().setFavorite(trackId, true) }

        givenMediaStoreHolds(listOf(track(1).copy(title = "Retagged", dateModified = MODIFIED_AT + 1_000L)))
        scanner.scanLibrary(ScanRequest())

        val stored = requireNotNull(database.trackDao().getTrackById(trackId))
        assertEquals("Retagged", stored.title)
        assertTrue(stored.isFavorite)
    }

    @Test
    fun `a track moved while the scan reads its old path keeps the new path`() = runTest {
        givenMediaStoreHolds(listOf(track(1)))
        scanner.scanLibrary(ScanRequest())
        val trackId = requireNotNull(database.trackDao().getByFilePath(path(1))).id
        val moved = File("$FOLDER/Moved/track-1.mp3")
        givenWhileReading { database.trackDao().moveFile(trackId, moved, folderId = null) }

        givenMediaStoreHolds(listOf(track(1).copy(title = "Retagged", dateModified = MODIFIED_AT + 1_000L)))
        val result = scanner.scanLibrary(ScanRequest())

        val stored = requireNotNull(database.trackDao().getTrackById(trackId))
        assertEquals(moved.absolutePath, stored.filePath)
        assertEquals("Track 1", stored.title)
        assertEquals(0, result.tracksUpdated)
    }

    @Test
    fun `tags edited while a forced scan reads the file are not overwritten by the older reading`() = runTest {
        givenMediaStoreHolds(listOf(track(1)))
        scanner.scanLibrary(ScanRequest())
        val trackId = requireNotNull(database.trackDao().getByFilePath(path(1))).id
        givenWhileReading { editTags(trackId) }

        val result = scanner.scanLibrary(ScanRequest(forceUpdateMetadata = true))

        assertEdited(trackId)
        assertEquals(0, result.tracksUpdated)
    }

    @Test
    fun `tags edited while MediaStore is being read survive the forced scan`() = runTest {
        givenMediaStoreHolds(listOf(track(1)))
        scanner.scanLibrary(ScanRequest())
        val trackId = requireNotNull(database.trackDao().getByFilePath(path(1))).id
        every { mediaStoreScanner.scan(any(), any()) } answers {
            runBlocking { editTags(trackId) }
            listOf(track(1))
        }

        scanner.scanLibrary(ScanRequest(forceUpdateMetadata = true))

        assertEdited(trackId)
    }

    /** What the tag editor leaves: new tags and length, stamped with the rewritten file's date. */
    private suspend fun editTags(trackId: Long) {
        val row = requireNotNull(database.trackDao().getTrackById(trackId))
        database.trackDao().update(row.copy(title = "Edited", duration = EDITED_DURATION_MS, dateModified = EDITED_AT))
    }

    private suspend fun assertEdited(trackId: Long) {
        val stored = requireNotNull(database.trackDao().getTrackById(trackId))
        assertEquals("Edited", stored.title)
        assertEquals(EDITED_DURATION_MS, stored.duration)
        assertEquals(EDITED_AT, stored.dateModified)
    }

    /** Runs [write] from inside the scan, after it took its fingerprints and before it writes the rows. */
    private fun givenWhileReading(write: suspend () -> Unit) {
        every { artworkCacheService.extractAndCache(any()) } answers {
            runBlocking { write() }
            null
        }
    }

    private fun givenMediaStoreHolds(tracks: List<ScannedTrackData>) {
        every { mediaStoreScanner.estimateTotalCount(any()) } returns tracks.size
        every { mediaStoreScanner.scan(any(), any()) } returns tracks
    }

    private fun track(index: Int) = ScannedTrackData(
        title = "Track $index",
        artist = "Artist ${index % 7}",
        album = "Album ${index % 11}",
        duration = TRACK_DURATION_MS,
        filePath = path(index),
        fileName = "track-$index.mp3",
        fileSize = 1024L,
        folderPath = FOLDER,
        dateModified = MODIFIED_AT,
    )

    private fun path(index: Int) = "$FOLDER/track-$index.mp3"

    private fun scannerPreferences(foldersAsAlbums: Boolean = false) = mockk<UserPreferencesRepository> {
        every { scannerPreferences } returns flowOf(ScannerPreferences(foldersAsAlbums = foldersAsAlbums))
    }

    private companion object {
        /** Two chunk boundaries in, so a batch that drops its tail cannot pass. */
        const val LIBRARY_SIZE = 450
        const val FOLDER = "/storage/emulated/0/NoSuchMusicFolder"
        const val TRACK_DURATION_MS = 200_000L
        const val MODIFIED_AT = 1_700_000_000_000L
        const val EDITED_AT = MODIFIED_AT + 5_000L
        const val EDITED_DURATION_MS = 150_000L
    }
}
