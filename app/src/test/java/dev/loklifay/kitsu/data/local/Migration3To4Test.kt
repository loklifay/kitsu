package dev.loklifay.kitsu.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Existing history is marked by the player's rule (half the track or four minutes); listening time is unchanged. */
@RunWith(RobolectricTestRunner::class)
class Migration3To4Test {

    private lateinit var databaseFile: File

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-migration", ".db").also { it.delete() }
        SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { db ->
            db.createSchema(version = 3)
            db.execSQL(
                "INSERT INTO tracks (id, title, artist, duration, file_path, file_name, file_size, " +
                    "is_favorite, date_added, date_modified) " +
                    "VALUES (1, 'Long', 'Artist', 600000, '/music/long.flac', 'long.flac', 1, 0, 1, 1)",
            )
            // A skip, a half that is past four minutes anyway, and four minutes of a ten-minute track.
            listOf(6_000L, 300_000L, 240_000L, 100_000L).forEachIndexed { index, played ->
                db.execSQL(
                    "INSERT INTO playback_history (track_id, played_at, duration_played, completed_playback) " +
                        "VALUES (1, ${PLAYED_AT + index}, $played, 0)",
                )
            }
        }
    }

    @After
    fun tearDown() {
        databaseFile.delete()
    }

    @Test
    fun `listens written before are marked as plays by the player's own rule`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .addMigrations(*MIGRATIONS)
            .build()
        try {
            val totals = database.playbackHistoryDao().observeTotalsInRange(PLAYED_AT, PLAYED_AT + 10).first()

            assertEquals(2, totals.plays)
            assertEquals(646_000L, totals.listenedMs)
            assertEquals(4, database.playbackHistoryDao().getAllForBackup().count { it.inHistory && it.inStatistics })
        } finally {
            database.close()
        }
    }

    private companion object {
        const val PLAYED_AT = 1_700_000_000_000L
    }
}
