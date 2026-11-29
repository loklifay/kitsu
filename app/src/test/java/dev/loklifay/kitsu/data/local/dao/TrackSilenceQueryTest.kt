package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackSilenceEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Boundaries stored on `tracks` would re-run every library list; a Room-style trigger counts writes to it. */
@RunWith(RobolectricTestRunner::class)
class TrackSilenceQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-silence", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insert(
            TrackEntity(
                id = TRACK_ID,
                title = "Numb",
                artist = "Linkin Park",
                duration = 185_000L,
                filePath = "/music/numb.mp3",
                fileName = "numb.mp3",
                fileSize = 1024L,
            ),
        )

        val sql = database.openHelper.writableDatabase
        sql.execSQL("CREATE TABLE track_writes (id INTEGER NOT NULL)")
        sql.execSQL(
            "CREATE TRIGGER track_writes_update AFTER UPDATE ON tracks " +
                "BEGIN INSERT INTO track_writes VALUES (NEW.id); END",
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    private fun writesToTracks(): Int = database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM track_writes")
        .use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    @Test
    fun `saving the boundaries leaves tracks untouched`() = runTest {
        database.trackSilenceDao().save(TRACK_ID, 1_200L, 183_000L, THRESHOLD)

        assertEquals(0, writesToTracks())
        assertEquals(
            TrackSilenceEntity(TRACK_ID, 1_200L, 183_000L, THRESHOLD),
            database.trackSilenceDao().getByTrackId(TRACK_ID),
        )
    }

    @Test
    fun `a second analysis replaces the first`() = runTest {
        database.trackSilenceDao().save(TRACK_ID, 1_200L, 183_000L, THRESHOLD)
        database.trackSilenceDao().save(TRACK_ID, 900L, 184_000L, THRESHOLD - 10)

        assertEquals(
            TrackSilenceEntity(TRACK_ID, 900L, 184_000L, THRESHOLD - 10),
            database.trackSilenceDao().getByTrackId(TRACK_ID),
        )
    }

    /** The analysis takes seconds, and a rescan may delete the track meanwhile; the foreign key refuses such a row. */
    @Test
    fun `boundaries for a track that no longer exists are not written`() = runTest {
        database.trackSilenceDao().save(MISSING_TRACK_ID, 1_200L, 183_000L, THRESHOLD)

        assertNull(database.trackSilenceDao().getByTrackId(MISSING_TRACK_ID))
    }

    /** A whole queue is read in one query: the length beside each row is what says it is plausible. */
    @Test
    fun `boundaries come back with the length of their own track`() = runTest {
        database.trackSilenceDao().save(TRACK_ID, 1_200L, 183_000L, THRESHOLD)

        val stored = database.trackSilenceDao().getWithDurations(listOf(TRACK_ID, MISSING_TRACK_ID))

        assertEquals(1, stored.size)
        assertEquals(TrackSilenceEntity(TRACK_ID, 1_200L, 183_000L, THRESHOLD), stored.first().silence)
        assertEquals(185_000L, stored.first().durationMs)
    }

    @Test
    fun `a rescan drops the boundaries of a file by its path`() = runTest {
        database.trackSilenceDao().save(TRACK_ID, 1_200L, 183_000L, THRESHOLD)

        database.trackSilenceDao().deleteByFilePaths(listOf("/music/numb.mp3"))

        assertNull(database.trackSilenceDao().getByTrackId(TRACK_ID))
    }

    private companion object {
        const val TRACK_ID = 1L
        const val MISSING_TRACK_ID = 2L
        const val THRESHOLD = -50
    }
}
