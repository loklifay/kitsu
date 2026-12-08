package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A read by id spans several statements once the ids outnumber what one `IN (...)` may bind. */
@RunWith(RobolectricTestRunner::class)
class TrackChunkedReadTest {

    private val ids = (1L..2L * SQL_BIND_CHUNK + 5).toList()

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-chunked", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insertAll(ids.map(::track))
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `ids repeated across chunks still read each row once`() = runTest {
        val requested = ids + ids.take(10) + MISSING_ID

        val rows = database.trackDao().getTracksIn(requested)

        assertEquals(ids, rows.map { it.id }.sorted())
    }

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Kavinsky",
        duration = 180_000,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
    )

    private companion object {
        const val MISSING_ID = 99_999L
    }
}
