package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The tags are read on first play and stored beside the track; a row stays valid only for the file
 * it was read from, which the track's modification time stands for.
 */
@RunWith(RobolectricTestRunner::class)
class TrackReplayGainQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-replay-gain", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        database.trackDao().insert(track(dateModified = 1_000L))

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

    private fun track(dateModified: Long) = TrackEntity(
        id = TRACK_ID,
        title = "Numb",
        artist = "Linkin Park",
        duration = 185_000L,
        filePath = "/music/numb.mp3",
        fileName = "numb.mp3",
        fileSize = 1024L,
        dateModified = dateModified,
    )

    private fun writesToTracks(): Int = database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM track_writes")
        .use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    @Test
    fun `a track never read has its path and no stored tags`() {
        val row = database.trackReplayGainDao().lookup(TRACK_ID)

        assertEquals("/music/numb.mp3", row?.filePath)
        assertNull(row?.stored)
    }

    @Test
    fun `stored tags come back and leave tracks untouched`() {
        database.trackReplayGainDao().save(TRACK_ID, 1_000L, -7.5f, 0.98f, -6.25f, 1.0f)

        val stored = database.trackReplayGainDao().lookup(TRACK_ID)?.stored
        assertEquals(-7.5f, stored?.trackGainDb)
        assertEquals(0.98f, stored?.trackPeak)
        assertEquals(-6.25f, stored?.albumGainDb)
        assertEquals(0, writesToTracks())
    }

    /** A file without tags is stored too, so it is not opened again on every play. */
    @Test
    fun `a file without tags is remembered as read`() {
        database.trackReplayGainDao().save(TRACK_ID, 1_000L, null, null, null, null)

        val stored = database.trackReplayGainDao().lookup(TRACK_ID)?.stored
        assertEquals(TRACK_ID, stored?.trackId)
        assertNull(stored?.trackGainDb)
    }

    /** A tag edit, a trim and a rescan of a changed file all move `date_modified`. */
    @Test
    fun `tags read from an older version of the file no longer count`() = runTest {
        database.trackReplayGainDao().save(TRACK_ID, 1_000L, -7.5f, 0.98f, null, null)

        database.trackDao().update(track(dateModified = 2_000L))

        assertNull(database.trackReplayGainDao().lookup(TRACK_ID)?.stored)
    }

    /** The file changed while it was read: its new version must be read again, not given the old tags. */
    @Test
    fun `tags read from a version of the file that changed meanwhile are not written`() = runTest {
        database.trackDao().update(track(dateModified = 2_000L))

        database.trackReplayGainDao().save(TRACK_ID, 1_000L, -7.5f, 0.98f, null, null)

        assertNull(database.trackReplayGainDao().lookup(TRACK_ID)?.stored)
    }

    @Test
    fun `tags for a track that no longer exists are not written`() {
        database.trackReplayGainDao().save(MISSING_TRACK_ID, 1_000L, -7.5f, 0.98f, null, null)

        assertNull(database.trackReplayGainDao().lookup(MISSING_TRACK_ID))
    }

    private companion object {
        const val TRACK_ID = 1L
        const val MISSING_TRACK_ID = 99L
    }
}
