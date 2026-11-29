package dev.loklifay.kitsu.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Room emits `CREATE TABLE` in entity order and an FTS entity's triggers reference its content table, so
 * `LyricsFtsEntity` before `LyricsCacheEntity` fails only a clean install ("no such table: lyrics_cache").
 */
@RunWith(RobolectricTestRunner::class)
class FreshDatabaseTest {

    @Test
    fun `a database built from scratch has every table and trigger`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File.createTempFile("kitsu-fresh", ".db").also { it.delete() }
        val db = Room.databaseBuilder(context, KitsuDatabase::class.java, dbFile.absolutePath).build()

        try {
            val tables = db.openHelper.writableDatabase
                .query("SELECT name FROM sqlite_master WHERE type = 'table'")
                .use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                }

            listOf(
                "tracks", "tracks_fts", "track_silence", "track_replay_gain", "track_loudness", "lyrics_cache",
                "lyrics_fts", "playlists", "device_profiles",
            )
                .forEach { table -> assertTrue("$table missing, have $tables", table in tables) }
        } finally {
            db.close()
            dbFile.delete()
        }
    }
}
