package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowMediaMetadataRetriever

/**
 * A row goes with its playlist entries, history and plays, so a scan deletes one only on evidence: a file it read
 * that the filters refuse, or a file confirmed missing under the same hold a move takes.
 */
@RunWith(RobolectricTestRunner::class)
class ScanRowRemovalTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var musicDir: File
    private lateinit var mediaStoreScanner: MediaStoreScanner
    private val fileMutations = FileMutations()
    private val artworkCacheService = mockk<ArtworkCacheService> {
        every { extractAndCache(any()) } returns null
        coJustRun { deleteUnreferenced() }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-removal", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        musicDir = File.createTempFile("kitsu-removal", "").also {
            it.delete()
            it.mkdirs()
        }
        mediaStoreScanner = mockk {
            every { estimateTotalCount(any()) } returns 1
            every { cueSheetPaths() } returns emptyList()
        }
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
        musicDir.deleteRecursively()
    }

    private fun scannerOf(
        fileSystemScanner: FileSystemScanner = mockk(relaxed = true),
        trackDao: TrackDao = database.trackDao(),
    ) = MediaScannerService(
        mediaStoreScanner = mediaStoreScanner,
        fileSystemScanner = fileSystemScanner,
        artworkCacheService = artworkCacheService,
        trackDao = trackDao,
        trackSilenceDao = database.trackSilenceDao(),
        albumDao = database.albumDao(),
        folderDao = database.folderDao(),
        graphWriter = LibraryGraphWriter(
            trackDao = database.trackDao(),
            albumDao = database.albumDao(),
            artistDao = database.artistDao(),
            folderDao = database.folderDao(),
            playlistDao = database.playlistDao(),
            preferences = mockk<UserPreferencesRepository> {
                every { scannerPreferences } returns flowOf(ScannerPreferences())
            },
            transactions = RoomTransactionRunner(database),
        ),
        playlistRepository = mockk<PlaylistRepository>(relaxed = true),
        albumTagProbe = mockk<AlbumTagProbe>(relaxed = true),
        cueSplitter = CueSplitter(),
        transactions = RoomTransactionRunner(database),
        fileMutations = fileMutations,
    )

    @Test
    fun `a file cut below the minimum length since the last scan loses its row`() = runTest {
        val file = audioFile("intro.mp3")
        val scanner = scannerOf()
        givenMediaStoreHolds(scanned(file, durationMs = 180_000L))
        scanner.scanLibrary(ScanRequest(minDurationMs = MIN_MS))

        givenMediaStoreHolds(scanned(file, durationMs = 10_000L, dateModified = MODIFIED_AT + 1_000L))
        val result = scanner.scanLibrary(ScanRequest(minDurationMs = MIN_MS))

        assertNull(database.trackDao().getByFilePath(file.absolutePath))
        assertEquals(1, result.tracksRemoved)
    }

    @Test
    fun `a file read again with another length corrects the playlists that hold it`() = runTest {
        val mix = audioFile("mix.mp3")
        givenMediaStoreHolds(scanned(mix, durationMs = 180_000L))
        scannerOf().scanLibrary(ScanRequest())
        val trackId = requireNotNull(database.trackDao().getByFilePath(mix.absolutePath)).id
        val playlistId = database.playlistDao().insert(PlaylistEntity(name = "Road"))
        database.playlistDao().addTracksToPlaylist(
            listOf(PlaylistTrackEntity(playlistId = playlistId, trackId = trackId, position = 0)),
        )
        database.playlistDao().refreshCounts(playlistId)
        val trimmed = mockk<FileSystemScanner>(relaxed = true) {
            every { scanSingleFile(mix.absolutePath, any()) } returns
                scanned(mix, durationMs = 60_000L, dateModified = MODIFIED_AT + 5_000L)
        }

        scannerOf(fileSystemScanner = trimmed).scanSingleFile(mix.absolutePath, ScanRequest())

        assertEquals(60_000L, database.playlistDao().getByIdOnce(playlistId)?.totalDuration)
    }

    @Test
    fun `a track trimmed to fit while the prune was choosing keeps its row and plays`() = runTest {
        val mix = audioFile("mix.mp3")
        givenMediaStoreHolds(scanned(mix, durationMs = 12 * 60_000L))
        scannerOf().scanLibrary(ScanRequest())
        val trackId = requireNotNull(database.trackDao().getByFilePath(mix.absolutePath)).id
        database.trackStatsDao().incrementPlayCount(trackId, timestamp = 42L)
        val trimming = object : TrackDao by database.trackDao() {
            override suspend fun getIdsOutsideDurationRange(minDurationMs: Long, maxDurationMs: Long): List<Long> =
                database.trackDao().getIdsOutsideDurationRange(minDurationMs, maxDurationMs).also {
                    val row = requireNotNull(database.trackDao().getTrackById(trackId))
                    database.trackDao().update(row.copy(duration = 8 * 60_000L))
                }
        }

        givenMediaStoreHolds()
        val result = scannerOf(trackDao = trimming).quickRescan(ScanRequest(maxDurationMs = MAX_MS))

        assertEquals(0, result.tracksRemoved)
        assertNotNull(database.trackDao().getTrackById(trackId))
        assertEquals(1, database.trackStatsDao().getByTrackId(trackId)?.playCount)
    }

    @Test
    fun `a file grown past the maximum length since the last scan loses its row`() = runTest {
        val file = audioFile("mix.mp3")
        val scanner = scannerOf()
        givenMediaStoreHolds(scanned(file, durationMs = 300_000L))
        scanner.scanLibrary(ScanRequest(maxDurationMs = MAX_MS))

        givenMediaStoreHolds(scanned(file, durationMs = 3_000_000L, dateModified = MODIFIED_AT + 1_000L))
        scanner.scanLibrary(ScanRequest(maxDurationMs = MAX_MS))

        assertNull(database.trackDao().getByFilePath(file.absolutePath))
    }

    @Test
    fun `a walked file now shorter than the minimum loses its row`() = runTest {
        val file = audioFile("intro.mp3")
        val walking = ScanRequest(customFolderPaths = listOf(musicDir.absolutePath), scanMediaStore = false)
        val scanner = scannerOf(FileSystemScanner())
        givenDuration(file, 180_000L)
        scanner.scanLibrary(walking)

        givenDuration(file, 10_000L)
        scanner.scanLibrary(walking.copy(minDurationMs = MIN_MS, forceUpdateMetadata = true))

        assertNull(database.trackDao().getByFilePath(file.absolutePath))
    }

    @Test
    fun `a file the walk cannot read keeps its row`() = runTest {
        val file = audioFile("intro.mp3")
        val walking = ScanRequest(customFolderPaths = listOf(musicDir.absolutePath), scanMediaStore = false)
        val scanner = scannerOf(FileSystemScanner())
        givenDuration(file, 180_000L)
        scanner.scanLibrary(walking)

        ShadowMediaMetadataRetriever.reset()
        scanner.scanLibrary(walking.copy(minDurationMs = MIN_MS, forceUpdateMetadata = true))

        assertNotNull(database.trackDao().getByFilePath(file.absolutePath))
    }

    @Test
    fun `a cancelled scan keeps the rows of files it read`() = runTest {
        val short = audioFile("intro.mp3")
        val scanner = scannerOf()
        givenMediaStoreHolds(scanned(short, durationMs = 180_000L))
        scanner.scanLibrary(ScanRequest())
        every { artworkCacheService.extractAndCache(any()) } answers {
            scanner.cancelScan()
            null
        }

        givenMediaStoreHolds(
            scanned(short, durationMs = 10_000L, dateModified = MODIFIED_AT + 1_000L),
            scanned(audioFile("first.mp3"), durationMs = 180_000L),
            scanned(audioFile("second.mp3"), durationMs = 180_000L),
        )
        scanner.scanLibrary(ScanRequest(minDurationMs = MIN_MS))

        assertNotNull(database.trackDao().getByFilePath(short.absolutePath))
    }

    @Test
    fun `a file on a volume that is gone keeps its row`() = runTest {
        val card = File(musicDir, "card").also { it.mkdirs() }
        val file = File(card, "intro.mp3").also { it.writeText("x") }
        val scanner = scannerOf()
        givenMediaStoreHolds(scanned(file, durationMs = 180_000L))
        scanner.scanLibrary(ScanRequest())

        card.deleteRecursively()
        givenMediaStoreHolds()
        scanner.scanLibrary(ScanRequest(minDurationMs = MIN_MS))

        assertNotNull(database.trackDao().getByFilePath(file.absolutePath))
    }

    @Test
    fun `a track moved while the scan looks for its file keeps its row and plays`() = runTest {
        val before = audioFile("nightcall.mp3")
        val after = File(musicDir, "Nightcall (Live).mp3")
        val scanner = scannerOf()
        givenMediaStoreHolds(scanned(before, durationMs = 180_000L))
        scanner.scanLibrary(ScanRequest())
        val trackId = requireNotNull(database.trackDao().getByFilePath(before.absolutePath)).id
        database.trackStatsDao().incrementPlayCount(trackId, timestamp = 42L)
        val renamed = CompletableDeferred<Unit>()
        val rowMayFollow = CompletableDeferred<Unit>()
        val move = async(Dispatchers.IO) {
            fileMutations.ofAll(listOf(before, after)) {
                before.renameTo(after)
                renamed.complete(Unit)
                rowMayFollow.await()
                database.trackDao().moveFile(trackId, after, folderId = null)
            }
        }
        renamed.await()

        // MediaStore has not caught up with the rename yet.
        givenMediaStoreHolds()
        val scan = async(Dispatchers.IO) { scanner.quickRescan(ScanRequest()) }
        val finishedEarly = withContext(Dispatchers.Default) { withTimeoutOrNull(WAIT_MS) { scan.await() } }
        rowMayFollow.complete(Unit)
        move.await()
        scan.await()

        assertNull(finishedEarly)
        val stored = requireNotNull(database.trackDao().getTrackById(trackId))
        assertEquals(after.absolutePath, stored.filePath)
        assertEquals(1, database.trackStatsDao().getByTrackId(trackId)?.playCount)
    }

    private fun givenMediaStoreHolds(vararg tracks: ScannedTrackData) {
        every { mediaStoreScanner.scan(any(), any()) } returns tracks.toList()
    }

    private fun givenDuration(file: File, durationMs: Long) = ShadowMediaMetadataRetriever.addMetadata(
        file.absolutePath,
        MediaMetadataRetriever.METADATA_KEY_DURATION,
        durationMs.toString(),
    )

    private fun audioFile(name: String) = File(musicDir, name).also { it.writeText("x") }

    private fun scanned(file: File, durationMs: Long, dateModified: Long = MODIFIED_AT) = ScannedTrackData(
        title = file.nameWithoutExtension,
        artist = "Kavinsky",
        duration = durationMs,
        filePath = file.absolutePath,
        fileName = file.name,
        fileSize = 1L,
        folderPath = requireNotNull(file.parent),
        dateModified = dateModified,
    )

    private companion object {
        const val MIN_MS = 30_000L
        const val MAX_MS = 10 * 60_000L
        const val MODIFIED_AT = 1_700_000_000_000L

        /** Long enough for an unguarded prune to finish; a guarded one waits for the move however long it takes. */
        const val WAIT_MS = 1_000L
    }
}
