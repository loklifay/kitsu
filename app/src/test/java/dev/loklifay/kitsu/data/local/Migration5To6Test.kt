package dev.loklifay.kitsu.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Queued listens survive the `scrobble_queue` rebuild with their duration in milliseconds. */
@RunWith(RobolectricTestRunner::class)
class Migration5To6Test {

    private lateinit var databaseFile: File

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-migration", ".db").also { it.delete() }
        SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { db ->
            db.createSchema(version = 5)
            db.execSQL(
                "INSERT INTO scrobble_queue (id, title, artist, album, duration_seconds, timestamp, retry_count, " +
                    "created_at, recording_mbid, release_mbid, release_group_mbid, track_mbid, artist_mbids, " +
                    "work_mbids) VALUES (1, 'Nightcall', 'Kavinsky', 'OutRun', 258, 1700000000, 4, 1, " +
                    "'rec', 'rel', 'group', 'track', 'a1;a2', 'w1')",
            )
            db.execSQL(
                "INSERT INTO scrobble_queue (id, title, artist, timestamp, retry_count, created_at) " +
                    "VALUES (2, 'Stream', 'Radio', 1700000300, 0, 2)",
            )
        }
    }

    @After
    fun tearDown() {
        databaseFile.delete()
    }

    @Test
    fun `queued listens keep their ids and tags and count their duration in milliseconds`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .addMigrations(*MIGRATIONS)
            .build()
        try {
            val (listen, stream) = database.scrobbleQueueDao().getPending()

            assertEquals(1L, listen.id)
            assertEquals(258_000L, listen.durationMs)
            assertEquals("OutRun", listen.album)
            assertEquals("rec", listen.recordingMbid)
            assertEquals("rel", listen.releaseMbid)
            assertEquals("group", listen.releaseGroupMbid)
            assertEquals("track", listen.trackMbid)
            assertEquals("a1;a2", listen.artistMbids)
            assertEquals("w1", listen.workMbids)
            assertEquals(2L, stream.id)
            assertNull(stream.durationMs)
            val columns = database.openHelper.writableDatabase
                .query("SELECT name FROM pragma_table_info('scrobble_queue')")
                .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
            assertFalse("retry_count" in columns)
        } finally {
            database.close()
        }
    }
}
