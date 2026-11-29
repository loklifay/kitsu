package dev.loklifay.kitsu.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A playlist cover set from a track's art before covers were copied points into the artwork store,
 * so the store's sweep must count it, or the cover goes with the last track that shared it.
 */
@RunWith(RobolectricTestRunner::class)
class ReferencedArtworkTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-artwork", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).build()
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a playlist cover in the artwork store keeps its file`() = runTest {
        database.playlistDao().insert(PlaylistEntity(name = "Night drive", coverUri = COVER))

        assertTrue(COVER in database.trackDao().getReferencedArtworkUris())
    }

    private companion object {
        const val COVER = "file:///data/user/0/dev.loklifay.kitsu/files/artwork/abc.jpg"
    }
}
