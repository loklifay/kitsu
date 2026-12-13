package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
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

    @Test
    fun `a track that is not in the library saves nothing and announces nothing`() = runTest {
        val lines = parser.parseLrc("[00:10.00] Строка")
        val changes = mutableListOf<UserLyricsChange>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { userLyrics.changes.collect { changes += it } }
        assertTrue(userLyrics.save(TRACK_ID, lines))
        val previous = userLyrics.stored(TRACK_ID)
        database.trackDao().deleteByIds(listOf(TRACK_ID))

        for (id in listOf(TRACK_ID, OPENED_FILE_ID)) {
            assertFalse(userLyrics.save(id, lines))
            assertFalse(userLyrics.replace(id, lines))
            assertFalse(userLyrics.saveIfStill(id, expected = null, lines))
            userLyrics.restore(id, previous)
            assertNull(userLyrics.stored(id))
        }
        assertEquals(listOf(UserLyricsChange(TRACK_ID)), changes)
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
        const val OPENED_FILE_ID = -5L
        const val NOW_MS = 10_000L
    }
}
