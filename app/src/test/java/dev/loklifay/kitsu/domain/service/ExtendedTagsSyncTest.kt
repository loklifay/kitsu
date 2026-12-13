package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.RetagOrigin
import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.dao.ExtendedTagsCandidate
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.service.replace.FileReplacer
import dev.loklifay.kitsu.domain.service.replace.ReplaceJournal
import dev.loklifay.kitsu.domain.service.tags.FileExtendedTags
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Against a real database: the stamp check, the satellite table and the sort keys are all SQL. */
@RunWith(RobolectricTestRunner::class)
class ExtendedTagsSyncTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var graphWriter: LibraryGraphWriter
    private lateinit var sync: ExtendedTagsSync
    private val workDir = Files.createTempDirectory("kitsu-extended").toFile()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-extended", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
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
        )
        sync = ExtendedTagsSync(
            trackDao = database.trackDao(),
            musicBrainzDao = database.trackMusicBrainzDao(),
            graphWriter = graphWriter,
            transactions = RoomTransactionRunner(database),
            progress = LibraryPassProgress(),
            ioDispatcher = Dispatchers.IO,
            scope = CoroutineScope(Dispatchers.IO),
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
        workDir.deleteRecursively()
    }

    @Test
    fun `tags read from the version a row holds are stored with their ids and the stamp`() = runTest {
        val id = givenTrack()

        val found = FileExtendedTags(BACH, MusicBrainzIds(recordingId = RECORDING))

        sync.store(listOf(ExtendedRead(id, PATH, MODIFIED, found)))

        val row = requireNotNull(database.trackDao().getTrackById(id))
        assertEquals("Johann Sebastian Bach", row.composer)
        assertEquals(MODIFIED, row.extendedTagsModified)
        assertEquals(RECORDING, database.trackMusicBrainzDao().get(id)?.recordingId)
    }

    @Test
    fun `tags read from a version the row no longer holds are dropped`() = runTest {
        val id = givenTrack()

        val found = FileExtendedTags(BACH, MusicBrainzIds(recordingId = RECORDING))

        sync.store(listOf(ExtendedRead(id, PATH, MODIFIED - 1, found)))

        val row = requireNotNull(database.trackDao().getTrackById(id))
        assertNull(row.composer)
        assertNull(row.extendedTagsModified)
        assertNull(database.trackMusicBrainzDao().get(id))
    }

    @Test
    fun `tags of a file that took the path of a moved track are not the track's`() = runTest {
        val id = givenTrack()
        database.trackDao().moveFile(id, File(pathOf("moved.flac")), folderId = null)

        val found = FileExtendedTags(BACH, MusicBrainzIds(recordingId = RECORDING))

        sync.store(listOf(ExtendedRead(id, PATH, MODIFIED, found)))

        val row = requireNotNull(database.trackDao().getTrackById(id))
        assertNull(row.composer)
        assertNull(row.extendedTagsModified)
        assertNull(database.trackMusicBrainzDao().get(id))
        assertEquals(listOf(id), database.trackDao().getExtendedTagsPending("", 10).map { it.id })
    }

    @Test
    fun `an unreadable file is stamped so the pass does not retry it, and keeps what it had`() = runTest {
        val id = givenTrack()
        sync.store(listOf(ExtendedRead(id, PATH, MODIFIED, FileExtendedTags(BACH, MusicBrainzIds()))))
        val stored = requireNotNull(database.trackDao().getTrackById(id))
        database.trackDao().update(stored.copy(dateModified = MODIFIED + 1))

        sync.store(listOf(ExtendedRead(id, PATH, MODIFIED + 1, found = null)))

        val row = requireNotNull(database.trackDao().getTrackById(id))
        assertEquals(MODIFIED + 1, row.extendedTagsModified)
        assertEquals("Johann Sebastian Bach", row.composer)
    }

    @Test
    fun `a year MediaStore missed fills the track and the album it created`() = runTest {
        val id = givenTrack(album = "Neon Orchard")
        graphWriter.onTracksRetagged(listOf(id), RetagOrigin())

        sync.store(listOf(ExtendedRead(id, PATH, MODIFIED, FileExtendedTags(BACH, MusicBrainzIds(), year = 2023))))

        val row = requireNotNull(database.trackDao().getTrackById(id))
        assertEquals(2023, row.year)
        assertEquals(2023, database.albumDao().getByIds(listOf(requireNotNull(row.albumId))).single().year)
    }

    @Test
    fun `the file's year replaces a stale one, but a cue track keeps its sheet's`() = runTest {
        val plain = givenTrack()
        val cue = givenTrack(name = "image.flac")
        val dao = database.trackDao()
        dao.update(requireNotNull(dao.getTrackById(plain)).copy(year = 2020))
        dao.update(requireNotNull(dao.getTrackById(cue)).copy(year = 1999, cueTrack = 2))

        val found = FileExtendedTags(BACH, MusicBrainzIds(), year = 2023)
        sync.store(
            listOf(
                ExtendedRead(plain, PATH, MODIFIED, found),
                ExtendedRead(cue, pathOf("image.flac"), MODIFIED, found),
            ),
        )

        assertEquals(2023, dao.getTrackById(plain)?.year)
        assertEquals(1999, dao.getTrackById(cue)?.year)
    }

    @Test
    fun `a composer read from the file is found by search`() = runTest {
        val id = givenTrack()

        sync.store(listOf(ExtendedRead(id, PATH, MODIFIED, FileExtendedTags(BACH, MusicBrainzIds()))))

        assertEquals(listOf(id), database.trackDao().searchFtsIds("bach*"))
        assertEquals(listOf(id), database.trackDao().searchFtsIds("composer:sebastian*"))
    }

    @Test
    fun `sort tags order the track, its album and its artist`() = runTest {
        val id = givenTrack(artist = "The Beatles", album = "The White Album")
        graphWriter.onTracksRetagged(listOf(id), RetagOrigin())
        val sorted = ExtendedTags(artistSort = "Beatles, The", albumSort = "White Album, The")

        sync.store(listOf(ExtendedRead(id, PATH, MODIFIED, FileExtendedTags(sorted, MusicBrainzIds()))))

        assertEquals("beatles, the", database.trackDao().getTrackById(id)?.artistKey)
        val artist = requireNotNull(database.artistDao().getByName("The Beatles"))
        assertEquals("Beatles, The", artist.nameSort)
        assertEquals("beatles, the", artist.nameKey)
        val album = requireNotNull(database.albumDao().getByNameAndArtist("The White Album", "The Beatles"))
        assertEquals("white album, the", album.nameKey)
        assertEquals("beatles, the", album.artistKey)
    }

    @Test
    fun `a featured artist does not take the sort tag of the whole credit`() = runTest {
        val id = givenTrack(artist = "The Weeknd feat. Daft Punk")
        graphWriter.onTracksRetagged(listOf(id), RetagOrigin())

        val found = FileExtendedTags(ExtendedTags(artistSort = "Weeknd, The"), MusicBrainzIds())

        sync.store(listOf(ExtendedRead(id, PATH, MODIFIED, found)))

        assertNull(database.artistDao().getByName("Daft Punk")?.nameSort)
        assertNull(database.artistDao().getByName("The Weeknd")?.nameSort)
    }

    @Test
    fun `a file is read for every row it makes, and a missing one not at all`() = runTest {
        val file = File(workDir, "song.flac")
        requireNotNull(javaClass.getResourceAsStream("/tagfixtures/silence.flac")).use { input ->
            file.outputStream().use(input::copyTo)
        }
        FileTagWriter(FileReplacer(workDir, null, ReplaceJournal(File(workDir, "journal"))))
            .write(file.path, null, TrackMetadataUpdate(extended = mapOf(ExtendedTag.BPM to "128")))

        val reads = sync.read(
            listOf(
                ExtendedTagsCandidate(1, file.path, MODIFIED, cueTrack = 0, cueSheet = null),
                ExtendedTagsCandidate(2, File(workDir, "gone.flac").path, MODIFIED, cueTrack = 0, cueSheet = null),
            ),
        )

        assertEquals(listOf(1L), reads.map { it.trackId })
        assertEquals(128, reads.single().found?.tags?.bpm)
    }

    private fun pathOf(name: String) = "/storage/emulated/0/Music/$name"

    private suspend fun givenTrack(
        artist: String = "Various",
        album: String? = null,
        name: String = "track.flac",
    ): Long = database.trackDao().insert(
        TrackEntity(
            title = "Track",
            artist = artist,
            album = album,
            duration = 200_000L,
            filePath = pathOf(name),
            fileName = name,
            fileSize = 1024L,
            dateModified = MODIFIED,
        ),
    )

    private companion object {
        const val PATH = "/storage/emulated/0/Music/track.flac"
        const val MODIFIED = 1_700_000_000_000L
        const val RECORDING = "b1c2f6d9-1f6d-4b6a-9b0c-6a1e8c1d4e7f"
        val BACH = ExtendedTags(composer = "Johann Sebastian Bach")
    }
}
