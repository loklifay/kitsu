package dev.loklifay.kitsu.domain.service.loudness

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.service.FileTagWriter
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.ReplayGainTagReader
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.domain.service.replace.FileReplacer
import dev.loklifay.kitsu.domain.service.replace.ReplaceJournal
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The measurement goes into real files and the row follows: new `date_modified`, the measurement
 * carried over without re-decoding. The fixtures are the tag writer's 0.2 s of silence.
 */
@RunWith(RobolectricTestRunner::class)
class LoudnessTagWriterTest {

    private lateinit var musicDir: File
    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var state: ReplayGainState
    private lateinit var writer: LoudnessTagWriter

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        musicDir = Files.createTempDirectory("kitsu-loudness-tags").toFile()
        databaseFile = File.createTempFile("kitsu-loudness-tags", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        database.albumDao().insert(AlbumEntity(id = ALBUM_ID, name = "Meteora", artist = "Linkin Park"))
        state = ReplayGainState(database.trackReplayGainDao(), database.trackLoudnessDao(), ReplayGainTagReader())
        writer = LoudnessTagWriter(
            context = context,
            loudnessDao = database.trackLoudnessDao(),
            trackDao = database.trackDao(),
            transactions = RoomTransactionRunner(database),
            replayGainState = state,
            fileTagWriter = FileTagWriter(FileReplacer(musicDir, null, ReplaceJournal(File(musicDir, "journal")))),
            cueTagWriter = mockk(relaxed = true),
            fileMutations = FileMutations(),
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
        musicDir.deleteRecursively()
    }

    @Test
    fun `a written file keeps its measurement and plays by the tags Kitsu wrote`() = runTest {
        val track = givenTrack(FIRST, "flac")
        measure(track, lufs = -20.0, peak = 0.5f)
        state.tags(FIRST)

        val writes = writer.plan(listOf(FIRST), LoudnessSource.TAGS)
        val written = writer.write(writes, isStopped = { false }) {}

        assertEquals(1, written)
        val row = requireNotNull(database.trackDao().getTrackById(FIRST))
        assertNotEquals(track.dateModified, row.dateModified)
        assertEquals(File(track.filePath).lastModified(), row.dateModified)
        assertEquals(-20.0, database.trackLoudnessDao().track(FIRST)?.integratedLufs)
        val tags = requireNotNull(state.tags(FIRST))
        assertEquals(2f, tags.trackGainDb)
        assertEquals(0.5f, tags.trackPeak)
        assertEquals(2f, tags.albumGainDb ?: 0f, TOLERANCE)
        assertEquals(emptyList<LoudnessTagWrite>(), writer.plan(listOf(FIRST), LoudnessSource.TAGS))
    }

    @Test
    fun `a file changed after the plan is skipped rather than given the old measurement`() = runTest {
        val track = givenTrack(FIRST, "flac")
        measure(track, lufs = -20.0, peak = 0.5f)
        val writes = writer.plan(listOf(FIRST), LoudnessSource.TAGS)
        // Another tool rewrote the file; no scan has seen it yet.
        File(track.filePath).setLastModified(LONG_AGO + 60_000L)

        val written = writer.write(writes, isStopped = { false }) {}

        assertEquals(0, written)
        assertEquals(LONG_AGO + 60_000L, File(track.filePath).lastModified())
        assertEquals(LONG_AGO, database.trackDao().getTrackById(FIRST)?.dateModified)
    }

    @Test
    fun `a track whose row moved on since the plan is skipped`() = runTest {
        val track = givenTrack(FIRST, "flac")
        measure(track, lufs = -20.0, peak = 0.5f)
        val writes = writer.plan(listOf(FIRST), LoudnessSource.TAGS)
        // Measured again, as after a trim that kept the file's date.
        measure(track, lufs = -14.0, peak = 0.9f)

        assertEquals(0, writer.write(writes, isStopped = { false }) {})
        assertEquals(LONG_AGO, File(track.filePath).lastModified())
    }

    @Test
    fun `the album's gain is written only once the whole album is measured`() = runTest {
        givenTrack(FIRST, "mp3").also { measure(it, lufs = -20.0, peak = 0.5f) }
        givenTrack(SECOND, "mp3")

        assertNull(writer.plan(listOf(FIRST), LoudnessSource.TAGS).single().values.albumGainDb)

        measure(requireNotNull(database.trackDao().getTrackById(SECOND)), lufs = -20.0, peak = 0.7f)

        val album = writer.plan(listOf(FIRST), LoudnessSource.TAGS).single().values
        assertEquals(2f, album.albumGainDb ?: 0f, TOLERANCE)
        assertEquals(0.7f, album.albumPeak)
    }

    @Test
    fun `a file in a format Kitsu cannot tag is not planned`() = runTest {
        givenTrack(FIRST, "wma").also { measure(it, lufs = -20.0, peak = 0.5f) }

        assertEquals(emptyList<LoudnessTagWrite>(), writer.plan(null, LoudnessSource.TAGS))
    }

    private suspend fun givenTrack(id: Long, extension: String): TrackEntity {
        val file = File(musicDir, "$id.$extension")
        javaClass.getResourceAsStream("/tagfixtures/silence.$extension")
            ?.use { input -> file.outputStream().use(input::copyTo) }
            ?: file.writeText("x")
        file.setLastModified(LONG_AGO)
        val track = TrackEntity(
            id = id,
            title = "Track $id",
            artist = "Linkin Park",
            albumId = ALBUM_ID,
            trackNumber = id.toInt(),
            duration = 200L,
            filePath = file.absolutePath,
            fileName = file.name,
            fileSize = file.length(),
            dateModified = LONG_AGO,
        )
        database.trackDao().insert(track)
        return track
    }

    /** A steady tone measures exactly; the histogram stands in for what the decoder would have produced. */
    private suspend fun measure(track: TrackEntity, lufs: Double, peak: Float) {
        val histogram = LoudnessMeter(RATE, channels = 2).apply { tone(lufs, seconds = 5) }.histogram
        database.trackLoudnessDao().save(track.id, track.dateModified, track.filePath, lufs, peak, histogram.encode())
    }

    private companion object {
        const val ALBUM_ID = 3L
        const val FIRST = 1L
        const val SECOND = 2L
        const val LONG_AGO = 1_000_000_000L
        const val RATE = 48_000
        const val TOLERANCE = 0.1f
    }
}
