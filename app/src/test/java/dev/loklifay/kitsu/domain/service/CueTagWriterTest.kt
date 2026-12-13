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
import dev.loklifay.kitsu.data.scanner.cue.parseCueSheet
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.domain.service.replace.FileReplacer
import io.mockk.coJustRun
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.charset.Charset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowMediaMetadataRetriever

/** An edit rewrites the sheet and rereads rows from it, so ids and history match what a scan makes. */
@RunWith(RobolectricTestRunner::class)
class CueTagWriterTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var musicDir: File
    private lateinit var image: File
    private lateinit var scanned: MutableList<File>
    private lateinit var sheet: File
    private lateinit var scanner: MediaScannerService
    private lateinit var fileTagWriter: FileTagWriter
    private lateinit var writer: CueTagWriter

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-cue-tags", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        musicDir = File.createTempFile("kitsu-cue-tags", "").also {
            it.delete()
            it.mkdirs()
        }
        image = File(musicDir, "image.flac").also { it.writeText("x") }
        scanned = mutableListOf(image)
        sheet = File(musicDir, "image.cue")
        ShadowMediaMetadataRetriever.addMetadata(
            image.absolutePath,
            MediaMetadataRetriever.METADATA_KEY_DURATION,
            IMAGE_LENGTH_MS.toString(),
        )
        val preferences = mockk<UserPreferencesRepository> {
            every { scannerPreferences } returns flowOf(ScannerPreferences())
        }
        val graphWriter = LibraryGraphWriter(
            trackDao = database.trackDao(),
            albumDao = database.albumDao(),
            artistDao = database.artistDao(),
            folderDao = database.folderDao(),
            playlistDao = database.playlistDao(),
            preferences = preferences,
            transactions = RoomTransactionRunner(database),
        )
        scanner = MediaScannerService(
            mediaStoreScanner = mockk<MediaStoreScanner> {
                every { estimateTotalCount(any()) } answers { scanned.size }
                every { scan(any(), any()) } answers { scanned.map(::scannedImage) }
            },
            fileSystemScanner = FileSystemScanner(),
            artworkCacheService = mockk<ArtworkCacheService> {
                every { extractAndCache(any()) } returns null
                coJustRun { deleteUnreferenced() }
            },
            trackDao = database.trackDao(),
            trackSilenceDao = database.trackSilenceDao(),
            albumDao = database.albumDao(),
            folderDao = database.folderDao(),
            graphWriter = graphWriter,
            playlistRepository = mockk<PlaylistRepository>(relaxed = true),
            albumTagProbe = mockk<AlbumTagProbe>(relaxed = true),
            cueSplitter = CueSplitter(),
            transactions = RoomTransactionRunner(database),
            fileMutations = FileMutations(),
        )
        fileTagWriter = FileTagWriter(FileReplacer(context, FileMutations()))
        writer = CueTagWriter(
            context = context,
            trackDao = database.trackDao(),
            loudnessDao = database.trackLoudnessDao(),
            graphWriter = graphWriter,
            fileTagWriter = fileTagWriter,
            fileReplacer = FileReplacer(context, FileMutations()),
            fileMutations = FileMutations(),
            mediaScannerService = scanner,
            preferences = preferences,
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
        musicDir.deleteRecursively()
    }

    @Test
    fun `a new title goes into the sheet, in its own charset, and retitles the same row`() = runTest {
        givenSheet()
        val before = trackNumber(2)

        val written = writer.write(listOf(before), TrackMetadataUpdate(title = "Звезда по имени Солнце"))

        assertEquals(listOf(CueTagWrite.Written(1)), written)
        val text = String(sheet.readBytes(), WINDOWS_1251)
        assertEquals("Звезда по имени Солнце", parseCueSheet(text)?.files?.single()?.tracks?.get(1)?.title)
        val after = trackNumber(2)
        assertEquals(before.id, after.id)
        assertEquals("Звезда по имени Солнце", after.title)
        assertEquals("Группа крови", trackNumber(1).title)
    }

    @Test
    fun `a new album moves every track of the sheet, and the old album goes`() = runTest {
        givenSheet()

        writer.write(listOf(trackNumber(1)), TrackMetadataUpdate(album = "Звезда по имени Солнце"))

        val rows = database.trackDao().getAllByFilePath(image.absolutePath)
        assertEquals(List(3) { "Звезда по имени Солнце" }, rows.map { it.album })
        assertEquals(1, rows.map { it.albumId }.distinct().size)
        assertEquals(1, database.albumDao().getAllIds().size)
    }

    @Test
    fun `a new album artist leaves the artist of tracks that took the sheet's`() = runTest {
        givenSheet()

        writer.write(listOf(trackNumber(1)), TrackMetadataUpdate(albumArtist = "Виктор Цой"))

        val rows = database.trackDao().getAllByFilePath(image.absolutePath)
        assertEquals(List(3) { "Кино" }, rows.map { it.artist })
        assertEquals(List(3) { "Виктор Цой" }, rows.map { it.albumArtist })
    }

    @Test
    fun `a sheet that lost the track since the scan is left as it is`() = runTest {
        givenSheet()
        val third = trackNumber(3)
        val shortened = sheetText("Группа крови", "Закрой за мной дверь, я ухожу").toByteArray(WINDOWS_1251)
        sheet.writeBytes(shortened)

        val written = writer.write(listOf(third), TrackMetadataUpdate(title = "Война"))

        assertEquals(listOf(CueTagWrite.Stopped(1, TagEditFailure.CHANGED)), written)
        assertEquals(shortened.toList(), sheet.readBytes().toList())
    }

    @Test
    fun `a sheet that cuts another file since the scan takes neither tags nor gains`() = runTest {
        givenSheet()
        val second = trackNumber(2)
        File(musicDir, "other.flac").writeText("y")
        val rewritten = sheetText(*TITLES, file = "other.flac").toByteArray(WINDOWS_1251)
        sheet.writeBytes(rewritten)

        val tags = writer.write(listOf(second), TrackMetadataUpdate(title = "Война"))
        val gains = writer.writeReplayGain(listOf(second), mapOf(second.id to ReplayGainValues(-2f, 0.5f, null, null)))

        assertEquals(listOf(CueTagWrite.Stopped(1, TagEditFailure.CHANGED)), tags)
        assertEquals(listOf(CueTagWrite.Stopped(1, TagEditFailure.CHANGED)), gains)
        assertEquals(rewritten.toList(), sheet.readBytes().toList())
    }

    @Test
    fun `a sheet renumbered since the scan is left as it is`() = runTest {
        givenSheet()
        val second = trackNumber(2)
        val renumbered = sheetText(*TITLES).replace("INDEX 01 01:00:00", "INDEX 01 00:30:00").toByteArray(WINDOWS_1251)
        sheet.writeBytes(renumbered)

        val written = writer.write(listOf(second), TrackMetadataUpdate(title = "Война"))

        assertEquals(listOf(CueTagWrite.Stopped(1, TagEditFailure.CHANGED)), written)
        assertEquals(renumbered.toList(), sheet.readBytes().toList())
    }

    @Test
    fun `a sheet that names the WAV the image was ripped from is still edited`() = runTest {
        givenSheet(file = "image.wav")

        val written = writer.write(listOf(trackNumber(2)), TrackMetadataUpdate(title = "Мама, мы все тяжело больны"))

        assertEquals(listOf(CueTagWrite.Written(1)), written)
        assertEquals("Мама, мы все тяжело больны", trackNumber(2).title)
    }

    @Test
    fun `an album edit covers every image of one sheet`() = runTest {
        val second = File(musicDir, "side b.flac").also { it.writeText("y") }
        ShadowMediaMetadataRetriever.addMetadata(
            second.absolutePath,
            MediaMetadataRetriever.METADATA_KEY_DURATION,
            IMAGE_LENGTH_MS.toString(),
        )
        scanned += second
        val sideB = (4..5).joinToString("") { number ->
            "  TRACK %02d AUDIO\r\n    INDEX 01 %02d:00:00\r\n".format(number, number - 4)
        }
        sheet.writeBytes((sheetText(*TITLES) + "FILE \"side b.flac\" WAVE\r\n" + sideB).toByteArray(WINDOWS_1251))
        scanner.scanLibrary(ScanRequest())
        val rows = database.trackDao().getByCueSheet(sheet.absolutePath)

        val written = writer.write(rows, TrackMetadataUpdate(album = "Ночь"))

        assertEquals(5, rows.size)
        assertEquals(listOf(CueTagWrite.Written(5)), written)
        assertEquals(List(5) { "Ночь" }, database.trackDao().getByCueSheet(sheet.absolutePath).map { it.album })
    }

    @Test
    fun `a sheet inside the image is edited in the image`() = runTest {
        val fixture = requireNotNull(javaClass.getResourceAsStream("/tagfixtures/silence.flac"))
        fixture.use { input -> image.outputStream().use(input::copyTo) }
        fileTagWriter.writeCueSheet(image.absolutePath, null, sheetText(*TITLES))
        scanner.scanLibrary(ScanRequest())

        val written = writer.write(listOf(trackNumber(2)), TrackMetadataUpdate(title = "Мама, мы все тяжело больны"))

        assertEquals(listOf(CueTagWrite.Written(1)), written)
        assertEquals("Мама, мы все тяжело больны", trackNumber(2).title)
    }

    /** The image's audio is untouched by a sheet edit, so decoding its span again would only cost time. */
    @Test
    fun `a sheet edit keeps the loudness measurement of the tracks`() = runTest {
        givenSheet(modifiedAt = LONG_AGO)
        val before = trackNumber(2)
        database.trackLoudnessDao().save(before.id, before.dateModified, before.filePath, -14.0, 0.9f, byteArrayOf(1))

        writer.write(listOf(before), TrackMetadataUpdate(title = "Звезда по имени Солнце"))

        val after = trackNumber(2)
        assertNotEquals(before.dateModified, after.dateModified)
        val kept = withContext(Dispatchers.IO) { database.trackLoudnessDao().track(after.id) }
        assertEquals(-14.0, kept?.integratedLufs)
    }

    @Test
    fun `gains go into the sheet as REM lines, the album's at the top`() = runTest {
        givenSheet()
        val second = trackNumber(2)

        val written = writer.writeReplayGain(
            listOf(second),
            mapOf(second.id to ReplayGainValues(-2f, 0.5f, -3.25f, 0.9f)),
        )

        assertEquals(listOf(CueTagWrite.Written(1)), written)
        val text = String(sheet.readBytes(), WINDOWS_1251)
        assertTrue("    REM REPLAYGAIN_TRACK_GAIN -2.00 dB\r\n" in text)
        val parsed = requireNotNull(parseCueSheet(text))
        assertEquals("-3.25 dB", parsed.remarks["REPLAYGAIN_ALBUM_GAIN"])
        assertEquals("-2.00 dB", parsed.files.single().tracks[1].remarks["REPLAYGAIN_TRACK_GAIN"])
        assertEquals(emptyMap<String, String>(), parsed.files.single().tracks[0].remarks)
        val read = ReplayGainTagReader().readCueTrack(image, sheet.absolutePath, 2)
        assertEquals(ReplayGainValues(-2f, 0.5f, -3.25f, 0.9f), read)
    }

    private suspend fun givenSheet(modifiedAt: Long? = null, file: String = "image.flac") {
        sheet.writeBytes(sheetText(*TITLES, file = file).toByteArray(WINDOWS_1251))
        modifiedAt?.let(sheet::setLastModified)
        scanner.scanLibrary(ScanRequest())
    }

    private suspend fun trackNumber(number: Int): TrackEntity =
        requireNotNull(database.trackDao().getByFileAndCueTrack(image.absolutePath, number))

    private fun scannedImage(image: File) = ScannedTrackData(
        title = image.nameWithoutExtension,
        artist = "Tagged",
        album = "Tagged album",
        duration = IMAGE_LENGTH_MS,
        filePath = image.absolutePath,
        fileName = image.name,
        fileSize = 1L,
        folderPath = musicDir.absolutePath,
        dateModified = image.lastModified(),
    )

    private fun sheetText(vararg titles: String, file: String = "image.flac"): String = buildString {
        append("PERFORMER \"Кино\"\r\n")
        append("TITLE \"Группа крови\"\r\n")
        append("FILE \"$file\" WAVE\r\n")
        titles.forEachIndexed { index, title ->
            append("  TRACK %02d AUDIO\r\n".format(index + 1))
            append("    TITLE \"$title\"\r\n")
            append("    INDEX 01 %02d:00:00\r\n".format(index))
        }
    }

    private companion object {
        const val IMAGE_LENGTH_MS = 20 * 60_000L
        const val LONG_AGO = 1_000_000_000L
        val TITLES = arrayOf("Группа крови", "Закрой за мной дверь, я ухожу", "Война")
        val WINDOWS_1251: Charset = Charset.forName("windows-1251")
    }
}
