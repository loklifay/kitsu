package dev.loklifay.kitsu.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A text cached before v3 keeps its row as a versionless answer, found by folded keys despite differing case. */
@RunWith(RobolectricTestRunner::class)
class Migration2To3Test {

    private lateinit var databaseFile: File

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-migration", ".db").also { it.delete() }
        SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { db ->
            db.createSchema(version = 2)
            db.execSQL(
                "INSERT INTO tracks (title, artist, duration, file_path, file_name, file_size, " +
                    "is_favorite, date_added, date_modified) " +
                    "VALUES ('ПЕСНЯ', 'Кино', 240000, '/music/song.flac', 'song.flac', 1, 0, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO lyrics_cache (title_key, artist_key, title, artist, plain_lyrics, provider, " +
                    "is_instrumental, cached_at) " +
                    "VALUES ('песня', 'кино', 'Песня', 'Кино', 'hello world', 'lrclib', 0, 1)",
            )
        }
    }

    @After
    fun tearDown() {
        databaseFile.delete()
    }

    @Test
    fun `a cached text stays a versionless answer and is still found through its track`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .addMigrations(*MIGRATIONS)
            .build()
        try {
            val dao = database.lyricsCacheDao()
            assertEquals(listOf(0L), dao.findVersions("песня", "кино").map { it.durationMs })

            val hit = dao.searchFts("hello*", limit = 10).single()
            assertEquals("песня" to "кино", hit.titleKey to hit.artistKey)
            assertEquals(listOf("ПЕСНЯ"), dao.tracksOf(listOf(hit.titleKey to hit.artistKey)).map { it.title })
        } finally {
            database.close()
        }
    }
}
