package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.ArtistEntity
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Room invalidates per row touched, so an unchanged count must not be written; a similar trigger counts writes. */
@RunWith(RobolectricTestRunner::class)
class CountUpdateQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-counts", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.albumDao().insert(AlbumEntity(id = 1, name = "Outrun", trackCount = 3, totalDuration = 540_000))
        database.artistDao().insert(ArtistEntity(id = 1, name = "Kavinsky", trackCount = 3, albumCount = 1))
        database.folderDao().insert(FolderEntity(id = 1, path = "/music/kavinsky", name = "kavinsky", trackCount = 3))

        val sql = database.openHelper.writableDatabase
        sql.execSQL("CREATE TABLE count_writes (source TEXT NOT NULL)")
        for (table in listOf("albums", "artists", "folders")) {
            sql.execSQL(
                "CREATE TRIGGER count_writes_$table AFTER UPDATE ON $table " +
                    "BEGIN INSERT INTO count_writes VALUES ('$table'); END",
            )
        }
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    private fun writesTo(table: String): Int =
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM count_writes WHERE source = '$table'")
            .use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }

    @Test
    fun `an unchanged count writes nothing`() = runTest {
        database.albumDao().updateTrackCount(1, 3, 540_000)
        database.artistDao().updateCounts(1, 3, 1)
        database.folderDao().updateTrackCount(1, 3)

        assertEquals(0, writesTo("albums"))
        assertEquals(0, writesTo("artists"))
        assertEquals(0, writesTo("folders"))
    }

    @Test
    fun `a changed count is written`() = runTest {
        database.albumDao().updateTrackCount(1, 3, 600_000)
        database.artistDao().updateCounts(1, 4, 1)
        database.folderDao().updateTrackCount(1, 2)

        assertEquals(1, writesTo("albums"))
        assertEquals(1, writesTo("artists"))
        assertEquals(1, writesTo("folders"))
    }
}
