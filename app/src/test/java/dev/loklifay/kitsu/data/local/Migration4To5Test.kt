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

/** Rows MediaStore left without a year are read from their files again; the rest keep their stamp. */
@RunWith(RobolectricTestRunner::class)
class Migration4To5Test {

    private lateinit var databaseFile: File

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-migration", ".db").also { it.delete() }
        SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { db ->
            db.createSchema(version = 4)
            listOf(1 to "NULL", 2 to "2020").forEach { (id, year) ->
                db.execSQL(
                    "INSERT INTO tracks (id, title, artist, duration, file_path, file_name, file_size, " +
                        "is_favorite, date_added, date_modified, year, extended_tags_modified) " +
                        "VALUES ($id, 'Track', 'Artist', 1, '/music/$id.flac', '$id.flac', 1, 0, 1, " +
                        "$STAMP, $year, $STAMP)",
                )
            }
        }
    }

    @After
    fun tearDown() {
        databaseFile.delete()
    }

    @Test
    fun `only the rows without a year are left for the extended tag pass`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .addMigrations(*MIGRATIONS)
            .build()
        try {
            val dao = database.trackDao()

            assertNull(dao.getTrackById(1)?.extendedTagsModified)
            assertEquals(STAMP, dao.getTrackById(2)?.extendedTagsModified)
        } finally {
            database.close()
        }
    }

    private companion object {
        const val STAMP = 1_700_000_000_000L
    }
}
