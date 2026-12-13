package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UserLyricsReplaceTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var userLyrics: UserLyrics
    private val parser = LyricsParserService()

    @Before
    fun setUp() = runTest {
        databaseFile = File.createTempFile("kitsu-user-lyrics", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).build()
        userLyrics = UserLyrics(database.userLyricsDao(), parser, { NOW_MS }, Dispatchers.IO)
        for (id in listOf(TRACK_ID, OTHER_ID)) {
            database.trackDao().insert(track(id))
            database.lyricsOffsetDao().save(id, 2_000L)
        }
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `another text drops the offset of its own track only`() = runTest {
        userLyrics.replace(TRACK_ID, parser.parseLrc("[00:10.00] Новая строка"))

        assertEquals("Новая строка", userLyrics.lines(TRACK_ID)?.single()?.text)
        assertNull(database.lyricsOffsetDao().offsetOf(TRACK_ID))
        assertEquals(2_000L, database.lyricsOffsetDao().offsetOf(OTHER_ID))
    }

    @Test
    fun `a saved version of the same text keeps the offset`() = runTest {
        userLyrics.save(TRACK_ID, parser.parseLrc("[00:10.00] Строка"))

        assertEquals(2_000L, database.lyricsOffsetDao().offsetOf(TRACK_ID))
    }

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Song $id",
        artist = "Artist",
        duration = 200_000L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1L,
    )

    private companion object {
        const val TRACK_ID = 1L
        const val OTHER_ID = 2L
        const val NOW_MS = 10_000L
    }
}
