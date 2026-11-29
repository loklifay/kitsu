package dev.loklifay.kitsu.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** `artist = :artist` is never true for NULL, so the scanner would re-insert artistless albums; `IS` is null-safe. */
@RunWith(RobolectricTestRunner::class)
class AlbumNullArtistLookupTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-albums", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `an album with no artist is found instead of being inserted a second time`() = runTest {
        val dao = database.albumDao()
        val id = dao.insert(AlbumEntity(name = "Outrun", artist = null))

        assertEquals(id, dao.getByNameAndArtist("Outrun", null)?.id)
        assertEquals(id, dao.getByIdentity("Outrun", null, "")?.id)
    }

    @Test
    fun `an album with an artist is still matched on it`() = runTest {
        val dao = database.albumDao()
        val anonymous = dao.insert(AlbumEntity(name = "Outrun", artist = null))
        val credited = dao.insert(AlbumEntity(name = "Outrun", artist = "Kavinsky"))

        assertEquals(credited, dao.getByNameAndArtist("Outrun", "Kavinsky")?.id)
        assertEquals(anonymous, dao.getByNameAndArtist("Outrun", null)?.id)
        assertNull(dao.getByNameAndArtist("Outrun", "Someone Else"))
    }

    @Test
    fun `per-folder albums keep the folder in their identity`() = runTest {
        val dao = database.albumDao()
        val first = dao.insert(AlbumEntity(name = "Live", artist = null, folderPath = "/music/a"))
        val second = dao.insert(AlbumEntity(name = "Live", artist = null, folderPath = "/music/b"))

        assertEquals(first, dao.getByIdentity("Live", null, "/music/a")?.id)
        assertEquals(second, dao.getByIdentity("Live", null, "/music/b")?.id)
        assertNotNull(dao.getByNameAndArtist("Live", null))
    }
}
