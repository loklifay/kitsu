package dev.loklifay.kitsu.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A v1 file built from the exported `1.json` is opened by Room, which validates the migrated result against v2. */
@RunWith(RobolectricTestRunner::class)
class Migration1To2Test {

    private lateinit var databaseFile: File

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-migration", ".db").also { it.delete() }
        SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { db ->
            db.createSchema(version = 1)
            db.execSQL(
                "INSERT INTO tracks (title, artist, album, duration, file_path, file_name, file_size, " +
                    "is_favorite, date_added, date_modified) " +
                    "VALUES ('Группа крови', 'Кино', 'Группа крови', 285000, '/music/kino.flac', 'kino.flac', " +
                    "1024, 1, 1, $MODIFIED)",
            )
            db.execSQL(
                "INSERT INTO scrobble_queue (title, artist, timestamp, retry_count, created_at) " +
                    "VALUES ('Группа крови', 'Кино', 1, 0, 1)",
            )
        }
    }

    @After
    fun tearDown() {
        databaseFile.delete()
    }

    @Test
    fun `a v1 library keeps its rows, its search index and waits for its extended tags`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .addMigrations(*MIGRATIONS)
            .build()
        try {
            val track = requireNotNull(database.trackDao().getTrackById(1))
            assertEquals("Кино", track.artist)
            assertEquals(true, track.isFavorite)
            assertNull(track.composer)
            assertNull(track.extendedTagsModified)
            assertEquals(listOf(1L), database.trackDao().searchFtsIds("кино*"))
            assertEquals(1, database.trackDao().countExtendedTagsPending())
            assertNull(database.trackMusicBrainzDao().get(1))
            assertEquals(1, database.scrobbleQueueDao().getPending().size)
        } finally {
            database.close()
        }
    }

    private companion object {
        const val MODIFIED = 1_700_000_000_000L
    }
}
