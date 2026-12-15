package dev.loklifay.kitsu.domain.service

import android.content.ContentResolver
import android.content.Context
import android.database.MatrixCursor
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.search.toSearchGlob
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A tag edit is one UPDATE per track, not one per tag, which would multiply commits, FTS trigger passes
 * and library list re-runs by the batch size. A trigger counts the writes to `tracks`.
 */
@RunWith(RobolectricTestRunner::class)
class TagEditRowWriteTest {

    private lateinit var musicDir: File
    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var service: TagEditorService
    private lateinit var resolver: ContentResolver
    private val fileTagWriter = mockk<FileTagWriter>()
    private val cueTagWriter = mockk<CueTagWriter>(relaxed = true)
    private val fileMutations = FileMutations()

    @Before
    fun setUp() {
        musicDir = File.createTempFile("kitsu-tags", "").also {
            it.delete()
            it.mkdirs()
        }
        databaseFile = File.createTempFile("kitsu-tags", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).build()

        resolver = mockk<ContentResolver> {
            every { query(any(), any(), any(), any(), any()) } answers {
                MatrixCursor(arrayOf(MediaStore.Audio.Media._ID)).apply { addRow(arrayOf<Any>(1L)) }
            }
            every { update(any(), any(), any(), any()) } returns 1
        }
        coEvery { fileTagWriter.write(any(), any(), any(), any()) } returns FileTagWriteResult.Written
        val graphWriter = LibraryGraphWriter(
            trackDao = database.trackDao(),
            albumDao = database.albumDao(),
            artistDao = database.artistDao(),
            folderDao = database.folderDao(),
            playlistDao = database.playlistDao(),
            preferences = scannerPreferences(),
            transactions = RoomTransactionRunner(database),
        )
        service = TagEditorService(
            context = mockk<Context>(relaxed = true) { every { contentResolver } returns resolver },
            database = database,
            trackDao = database.trackDao(),
            loudnessDao = database.trackLoudnessDao(),
            graphWriter = graphWriter,
            musicBrainzApi = mockk(relaxed = true),
            musicBrainzThrottle = mockk(relaxed = true),
            fileTagWriter = fileTagWriter,
            artworkStore = mockk(relaxed = true),
            cueTagWriter = cueTagWriter,
            extendedTagsSync = ExtendedTagsSync(
                trackDao = database.trackDao(),
                musicBrainzDao = database.trackMusicBrainzDao(),
                graphWriter = graphWriter,
                transactions = RoomTransactionRunner(database),
                progress = LibraryPassProgress(),
                ioDispatcher = Dispatchers.IO,
                scope = CoroutineScope(Dispatchers.IO),
            ),
            fileMutations = fileMutations,
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
        musicDir.listFiles().orEmpty().forEach { it.setWritable(true) }
        musicDir.deleteRecursively()
    }

    @Test
    fun `a batch edit writes each track's row once and keeps the tags it did not set`() = runTest {
        val tracks = (1..3).map { givenTrack(it) }
        countWritesToTracks()

        service.batchUpdate(tracks.map { it.id }, TrackMetadataUpdate(artist = "One Artist", year = 1999))

        assertEquals(3, writesToTracks())
        for (track in tracks) {
            val stored = requireNotNull(database.trackDao().getTrackById(track.id))
            assertEquals("One Artist", stored.artist)
            assertEquals(1999, stored.year)
            assertEquals(track.title, stored.title)
            assertEquals(File(track.filePath).lastModified(), stored.dateModified)
        }
    }

    /** Only the tags changed: decoding the whole file again for its new version would measure the same audio. */
    @Test
    fun `an edited file keeps its loudness measurement`() = runTest {
        val track = givenTrack(1)
        database.trackLoudnessDao().save(track.id, track.dateModified, track.filePath, -14.0, 0.9f, byteArrayOf(1))

        service.batchUpdate(listOf(track.id), TrackMetadataUpdate(artist = "One Artist"))

        val kept = withContext(Dispatchers.IO) { database.trackLoudnessDao().track(track.id) }
        assertEquals(-14.0, kept?.integratedLufs)
    }

    /** A single edit of a file the batch just wrote must not land between that write and the batch's row. */
    @Test
    fun `a batch holds each file until its row is stored`() = runTest {
        val track = givenTrack(1)
        var artistSeenByTheNextWriter: String? = null
        var nextWriter: Job? = null
        coEvery { fileTagWriter.write(track.filePath, any(), any(), any()) } coAnswers {
            nextWriter = backgroundScope.launch {
                fileMutations.of(File(track.filePath)) {
                    artistSeenByTheNextWriter = database.trackDao().getTrackById(track.id)?.artist
                }
            }
            FileTagWriteResult.Written
        }

        service.batchUpdate(listOf(track.id), TrackMetadataUpdate(artist = "One Artist"))
        nextWriter?.join()

        assertEquals("One Artist", artistSeenByTheNextWriter)
    }

    @Test
    fun `an edit follows a file moved after the editor opened, and leaves the file now at the old path alone`() =
        runTest {
            val track = givenTrack(1)
            val opened = FileVersion.of(File(track.filePath))
            val moved = moveAway(track)
            File(track.filePath).writeText("another track")

            val result = service.updateMetadata(track.id, opened, TrackMetadataUpdate(artist = "One Artist"))

            assertEquals(TagEditResult.Success, result)
            coVerify { fileTagWriter.write(moved.path, any(), any(), any(), any()) }
            coVerify(exactly = 0) { fileTagWriter.write(track.filePath, any(), any(), any(), any()) }
            assertEquals("One Artist", database.trackDao().getTrackById(track.id)?.artist)
        }

    @Test
    fun `an edit of a file rewritten after the editor opened is refused`() = runTest {
        val track = givenTrack(1)
        val opened = FileVersion.of(File(track.filePath))
        File(track.filePath).writeText("rewritten elsewhere")

        val result = service.updateMetadata(track.id, opened, TrackMetadataUpdate(artist = "One Artist"))

        assertEquals(TagEditResult.Error(TagEditFailure.CHANGED), result)
        coVerify(exactly = 0) { fileTagWriter.write(any(), any(), any(), any(), any()) }
        assertEquals(track.artist, database.trackDao().getTrackById(track.id)?.artist)
    }

    /** The move lands while the batch waits for the file, after it read the row. */
    @Test
    fun `a batch follows a file moved while it waited for the file`() = runTest {
        val track = givenTrack(1)
        val held = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = backgroundScope.launch(Dispatchers.IO) {
            fileMutations.of(File(track.filePath)) {
                held.complete(Unit)
                release.await()
            }
        }
        held.await()
        val batch = backgroundScope.async(Dispatchers.IO) {
            service.batchUpdate(listOf(track.id), TrackMetadataUpdate(artist = "One Artist"))
        }
        // The batch has read the row and is waiting for the file.
        withContext(Dispatchers.IO) { Thread.sleep(BATCH_WAIT_MS) }
        val moved = moveAway(track)
        File(track.filePath).writeText("another track")
        release.complete(Unit)
        holder.join()

        assertEquals(BatchTagEditResult.Applied(succeeded = 1, total = 1), batch.await())
        coVerify { fileTagWriter.write(moved.path, any(), any(), any(), any()) }
        coVerify(exactly = 0) { fileTagWriter.write(track.filePath, any(), any(), any(), any()) }
    }

    @Test
    fun `a file that could not be rewritten keeps its row as it was`() = runTest {
        val kept = givenTrack(1)
        val edited = givenTrack(2)
        coEvery { fileTagWriter.write(kept.filePath, any(), any(), any()) } returns
            FileTagWriteResult.Failed("read-only")

        val result = service.batchUpdate(listOf(kept.id, edited.id), TrackMetadataUpdate(artist = "One Artist"))

        assertEquals(BatchTagEditResult.Applied(succeeded = 1, total = 2), result)
        assertEquals(kept.artist, database.trackDao().getTrackById(kept.id)?.artist)
        assertEquals("One Artist", database.trackDao().getTrackById(edited.id)?.artist)
    }

    @Test
    fun `a batch with a file that needs consent writes nothing before it`() = runTest {
        val writable = givenTrack(1)
        val refused = givenTrack(2)
        givenConsentNeededFor(refused)

        val result = service.batchUpdate(listOf(writable.id, refused.id), TrackMetadataUpdate(artist = "One Artist"))

        assertEquals(1, (result as BatchTagEditResult.NeedsConsent).uris.size)
        coVerify(exactly = 0) { fileTagWriter.write(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { cueTagWriter.write(any(), any()) }
        verify(exactly = 0) { resolver.update(any(), any(), any(), any()) }
        verify(exactly = 0) { resolver.openFileDescriptor(any(), match { it != "rw" }) }
        assertEquals(writable.artist, database.trackDao().getTrackById(writable.id)?.artist)
    }

    @Test
    fun `an edit of the cover alone asks for the consent it needs`() = runTest {
        val track = givenTrack(1)
        givenConsentNeededFor(track)

        val result = service.updateMetadata(track.id, opened = null, TrackMetadataUpdate(), removeArtwork = true)

        assertTrue(result is TagEditResult.NeedsConsent)
        coVerify(exactly = 0) { fileTagWriter.write(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a cleared album goes back to no album, as a scan stores a missing tag`() = runTest {
        val track = givenTrack(1)
        database.trackDao().update(track.copy(album = "Record", genre = "Rock"))

        service.batchUpdate(listOf(track.id), TrackMetadataUpdate(album = ""))

        val stored = requireNotNull(database.trackDao().getTrackById(track.id))
        assertEquals(null, stored.album)
        assertEquals(null, stored.albumKey)
        assertEquals("Rock", stored.genre)
    }

    @Test
    fun `a cue track in a batch is edited in its sheet and never written into the image`() = runTest {
        val plain = givenTrack(1)
        val image = File(musicDir, "image.flac").also { it.writeText("x") }
        val cueRow = TrackEntity(
            title = "Война",
            artist = "Кино",
            duration = 60_000L,
            filePath = image.absolutePath,
            fileName = image.name,
            fileSize = 1L,
            cueTrack = 3,
            cueStartUs = 120_000_000L,
            cueSheet = File(musicDir, "image.cue").absolutePath,
        )
        val cue = cueRow.copy(id = database.trackDao().insert(cueRow))
        coEvery { cueTagWriter.write(any(), any()) } returns listOf(CueTagWrite.Written(1))

        val result = service.batchUpdate(listOf(plain.id, cue.id), TrackMetadataUpdate(artist = "One Artist"))

        assertEquals(BatchTagEditResult.Applied(succeeded = 2, total = 2), result)
        coVerify { cueTagWriter.write(match { rows -> rows.map { it.id } == listOf(cue.id) }, any()) }
        coVerify(exactly = 0) { fileTagWriter.write(image.absolutePath, any(), any(), any()) }
    }

    @Test
    fun `suggestions match a Cyrillic prefix in either case, most used first`() = runTest {
        listOf("Кино", "Кино", "кинотеатр", "Ария").forEachIndexed { index, artist ->
            val track = givenTrack(index + 1)
            database.trackDao().update(track.copy(artist = artist))
        }

        val suggested = database.trackDao().suggestArtists("кин".toSearchGlob() + "*", limit = 5)

        assertEquals(listOf("Кино", "кинотеатр"), suggested)
    }

    private suspend fun givenTrack(index: Int): TrackEntity {
        val file = File(musicDir, "track-$index.mp3").also { it.writeText("x") }
        val track = TrackEntity(
            title = "Track $index",
            artist = "Various",
            duration = 200_000L,
            filePath = file.absolutePath,
            fileName = file.name,
            fileSize = 1L,
            dateModified = 0L,
        )
        return track.copy(id = database.trackDao().insert(track))
    }

    private fun givenConsentNeededFor(track: TrackEntity) {
        check(File(track.filePath).setWritable(false))
        every { resolver.openFileDescriptor(any(), "rw") } throws SecurityException("consent first")
    }

    /** What a Wi-Fi rename does: the file and its row move together, the file's version stays. */
    private suspend fun moveAway(track: TrackEntity): File {
        val target = File(musicDir, "moved-${track.fileName}")
        check(File(track.filePath).renameTo(target))
        database.trackDao().update(track.copy(filePath = target.absolutePath, fileName = target.name))
        return target
    }

    private fun countWritesToTracks() {
        val sql = database.openHelper.writableDatabase
        sql.execSQL("CREATE TABLE track_writes (id INTEGER NOT NULL)")
        sql.execSQL(
            "CREATE TRIGGER track_writes_update AFTER UPDATE ON tracks " +
                "BEGIN INSERT INTO track_writes VALUES (NEW.id); END",
        )
    }

    private fun writesToTracks(): Int = database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM track_writes")
        .use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun scannerPreferences(foldersAsAlbums: Boolean = false) = mockk<UserPreferencesRepository> {
        every { scannerPreferences } returns flowOf(ScannerPreferences(foldersAsAlbums = foldersAsAlbums))
    }

    private companion object {
        /** Long enough for the batch to read the row and reach the held file. */
        const val BATCH_WAIT_MS = 500L
    }
}
