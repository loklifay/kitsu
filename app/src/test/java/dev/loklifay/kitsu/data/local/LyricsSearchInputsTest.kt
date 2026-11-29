package dev.loklifay.kitsu.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A lyrics hit leads to its track, so an open search has to hear about the track changing too. */
@RunWith(RobolectricTestRunner::class)
class LyricsSearchInputsTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-lyrics-search", ".db").also { it.delete() }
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
    fun `hiding a track runs an open lyrics search again`() = runTest {
        val row = TrackEntity(
            title = "Группа крови",
            artist = "Кино",
            duration = 1L,
            filePath = "/music/kino.mp3",
            fileName = "kino.mp3",
            fileSize = 1L,
        )
        val id = database.trackDao().insert(row)

        database.lyricsCacheDao().observeSearchInputs().test {
            awaitItem()
            database.trackDao().update(row.copy(id = id, isHidden = true))
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
