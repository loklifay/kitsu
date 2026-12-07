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
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.scanner.AlbumTagProbe
import dev.loklifay.kitsu.data.scanner.FileSystemScanner
import dev.loklifay.kitsu.data.scanner.MediaStoreScanner
import dev.loklifay.kitsu.data.scanner.ScanRequest
import dev.loklifay.kitsu.data.scanner.ScannedTrackData
import dev.loklifay.kitsu.data.scanner.cue.CueSplitter
import dev.loklifay.kitsu.data.scanner.cue.flacWithComment
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coJustRun
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowMediaMetadataRetriever

/**
 * A cue image is one file and several rows. The sheet can appear, change or go while the image stays
 * untouched, and each of those has to leave exactly the rows the file now makes.
 */
@RunWith(RobolectricTestRunner::class)
class ScanCueSheetTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var musicDir: File
    private lateinit var image: File
    private lateinit var sheet: File
    private lateinit var mediaStoreScanner: MediaStoreScanner
    private lateinit var scanner: MediaScannerService

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-cue", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        musicDir = File.createTempFile("kitsu-cue", "").also {
            it.delete()
            it.mkdirs()
        }
        image = File(musicDir, "image.flac").also { it.writeText("x") }
        sheet = File(musicDir, "image.cue")
        mediaStoreScanner = mockk {
            every { estimateTotalCount(any()) } returns 1
            every { scan(any(), any()) } returns listOf(scannedImage())
            every { cueSheetPaths() } returns emptyList()
        }
        scanner = scannerOf(mockk<FileSystemScanner>(relaxed = true))
    }

    private fun scannerOf(fileSystemScanner: FileSystemScanner) = MediaScannerService(
        mediaStoreScanner = mediaStoreScanner,
        fileSystemScanner = fileSystemScanner,
        artworkCacheService = mockk<ArtworkCacheService> {
            every { extractAndCache(any()) } returns null
            coJustRun { deleteUnreferenced() }
        },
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
            preferences = mockk<UserPreferencesRepository> {
                every { scannerPreferences } returns flowOf(ScannerPreferences())
            },
            transactions = RoomTransactionRunner(database),
        ),
        playlistRepository = mockk<PlaylistRepository>(relaxed = true),
        albumTagProbe = mockk<AlbumTagProbe>(relaxed = true),
        cueSplitter = CueSplitter(),
        transactions = RoomTransactionRunner(database),
        fileMutations = FileMutations(),
    )

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
        musicDir.deleteRecursively()
    }

    @Test
    fun `a sheet beside an image replaces its row with one row per track`() = runTest {
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))

        val result = scanner.scanLibrary(ScanRequest())

        assertEquals(3, result.tracksAdded)
        val rows = database.trackDao().getAllByFilePath(image.absolutePath)
        assertEquals(listOf(1, 2, 3), rows.map { it.cueTrack })
        assertEquals(listOf("Song A", "Song B", "Song C"), rows.map { it.title })
        assertEquals(listOf(0L, 60_000_000L, 120_000_000L), rows.map { it.cueStartUs })
        assertEquals(listOf(60_000_000L, 120_000_000L, null), rows.map { it.cueEndUs })
        assertEquals(listOf(60_000L, 60_000L, IMAGE_LENGTH_MS - 120_000L), rows.map { it.duration })
        assertNull(database.trackDao().getByFilePath(image.absolutePath))
    }

    @Test
    fun `the image's own row goes once a sheet appears, and comes back once it is gone`() = runTest {
        scanner.scanLibrary(ScanRequest())
        assertEquals(listOf(0), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })

        sheet.writeText(sheetText("Song A", "Song B", "Song C"))
        scanner.scanLibrary(ScanRequest())
        assertEquals(listOf(1, 2, 3), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })

        sheet.delete()
        scanner.scanLibrary(ScanRequest())
        assertEquals(listOf(0), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })
    }

    @Test
    fun `an edited sheet retitles its tracks in place and drops the one it lost`() = runTest {
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))
        scanner.scanLibrary(ScanRequest())
        val firstId = database.trackDao().getByFileAndCueTrack(image.absolutePath, 1)?.id

        sheet.writeText(sheetText("Renamed A", "Song B"))
        sheet.setLastModified(sheet.lastModified() + 10_000L)
        scanner.scanLibrary(ScanRequest())

        val rows = database.trackDao().getAllByFilePath(image.absolutePath)
        assertEquals(listOf("Renamed A", "Song B"), rows.map { it.title })
        assertEquals(firstId, rows.first().id)
        assertEquals(null, rows.last().cueEndUs)
    }

    @Test
    fun `with sheets not read an image stays whole, and its tracks give way to it`() = runTest {
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))
        scanner.scanLibrary(ScanRequest())

        scanner.scanLibrary(ScanRequest(readCueSheets = false))

        assertEquals(listOf(0), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })
    }

    @Test
    fun `with sheets not read an image over the maximum length leaves no track behind`() = runTest {
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))
        scanner.scanLibrary(ScanRequest())

        scanner.scanLibrary(ScanRequest(readCueSheets = false, maxDurationMs = IMAGE_LENGTH_MS / 2))

        assertEquals(emptyList<Int>(), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })
    }

    @Test
    fun `scanning an unchanged image and sheet twice writes nothing`() = runTest {
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))
        scanner.scanLibrary(ScanRequest())

        val second = scanner.scanLibrary(ScanRequest())

        assertEquals(0, second.tracksAdded)
        assertEquals(0, second.tracksUpdated)
        assertEquals(0, second.tracksRemoved)
    }

    @Test
    fun `a whole FLAC the library read before carrying a sheet inside is cut once it is checked`() = runTest {
        image.writeBytes(flacWithComment("CUESHEET=" + sheetText("Song A", "Song B", "Song C")))
        ShadowMediaMetadataRetriever.addMetadata(
            image.absolutePath,
            MediaMetadataRetriever.METADATA_KEY_DURATION,
            IMAGE_LENGTH_MS.toString(),
        )
        database.trackDao().insert(
            TrackEntity(
                title = "image",
                artist = "",
                duration = IMAGE_LENGTH_MS,
                filePath = image.absolutePath,
                fileName = image.name,
                fileSize = image.length(),
                dateModified = image.lastModified(),
            ),
        )
        val walking = ScanRequest(customFolderPaths = listOf(musicDir.absolutePath), scanMediaStore = false)

        val read = scannerOf(FileSystemScanner()).splitEmbeddedCueImages(walking)

        assertEquals(1, read)
        assertEquals(listOf(1, 2, 3), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })
    }

    @Test
    fun `a sheet that arrives beside an image already in the library cuts it at once`() = runTest {
        ShadowMediaMetadataRetriever.addMetadata(
            image.absolutePath,
            MediaMetadataRetriever.METADATA_KEY_DURATION,
            IMAGE_LENGTH_MS.toString(),
        )
        scanner.scanLibrary(ScanRequest())
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))

        val read = scannerOf(FileSystemScanner()).scanCueSheet(sheet.path, ScanRequest())

        assertEquals(1, read)
        assertEquals(listOf(1, 2, 3), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })
    }

    @Test
    fun `a sheet put beside an image the library holds whole cuts it on the next check`() = runTest {
        givenImageDuration()
        scanner.scanLibrary(ScanRequest())
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))
        every { mediaStoreScanner.cueSheetPaths() } returns listOf(sheet.path)

        val read = scannerOf(FileSystemScanner()).refreshCueSheets(ScanRequest())

        assertEquals(1, read)
        assertEquals(listOf(1, 2, 3), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })
    }

    @Test
    fun `a sheet that is gone puts its image back whole on the next check`() = runTest {
        givenImageDuration()
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))
        scanner.scanLibrary(ScanRequest())
        sheet.delete()

        val read = scannerOf(FileSystemScanner()).refreshCueSheets(ScanRequest())

        assertEquals(1, read)
        assertEquals(listOf(0), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })
    }

    @Test
    fun `an edited sheet retitles its tracks on the next check, an unchanged one is not read`() = runTest {
        givenImageDuration()
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))
        scanner.scanLibrary(ScanRequest())
        val checking = scannerOf(FileSystemScanner())
        assertEquals(0, checking.refreshCueSheets(ScanRequest()))

        sheet.writeText(sheetText("Renamed A", "Song B", "Song C"))
        sheet.setLastModified(sheet.lastModified() + 10_000L)

        assertEquals(1, checking.refreshCueSheets(ScanRequest()))
        assertEquals("Renamed A", database.trackDao().getByFileAndCueTrack(image.absolutePath, 1)?.title)
    }

    @Test
    fun `a sheet that does not cut its image is not read again on every check`() = runTest {
        givenImageDuration()
        scanner.scanLibrary(ScanRequest())
        sheet.writeText(sheetText("Only song"))
        every { mediaStoreScanner.cueSheetPaths() } returns listOf(sheet.path)

        val read = scannerOf(FileSystemScanner()).refreshCueSheets(ScanRequest())

        assertEquals(0, read)
    }

    @Test
    fun `the duration filters judge each track, not the whole image`() = runTest {
        sheet.writeText(sheetText("Song A", "Song B", "Song C"))

        scanner.scanLibrary(ScanRequest(minDurationMs = 30_000L, maxDurationMs = 10 * 60_000L))

        assertEquals(listOf(1, 2), database.trackDao().getAllByFilePath(image.absolutePath).map { it.cueTrack })
    }

    private fun givenImageDuration() = ShadowMediaMetadataRetriever.addMetadata(
        image.absolutePath,
        MediaMetadataRetriever.METADATA_KEY_DURATION,
        IMAGE_LENGTH_MS.toString(),
    )

    private fun scannedImage() = ScannedTrackData(
        title = "image",
        artist = "Tagged",
        album = "Tagged album",
        duration = IMAGE_LENGTH_MS,
        filePath = image.absolutePath,
        fileName = image.name,
        fileSize = 1L,
        folderPath = musicDir.absolutePath,
        dateModified = image.lastModified(),
    )

    private fun sheetText(vararg titles: String): String = buildString {
        appendLine("PERFORMER \"Кино\"")
        appendLine("TITLE \"Группа крови\"")
        appendLine("FILE \"image.flac\" WAVE")
        titles.forEachIndexed { index, title ->
            appendLine("  TRACK %02d AUDIO".format(index + 1))
            appendLine("    TITLE \"$title\"")
            appendLine("    INDEX 01 %02d:00:00".format(index))
        }
    }

    private companion object {
        /** Long enough for the last track to pass a ten-minute maximum only if it is not the whole image. */
        const val IMAGE_LENGTH_MS = 20 * 60_000L
    }
}
