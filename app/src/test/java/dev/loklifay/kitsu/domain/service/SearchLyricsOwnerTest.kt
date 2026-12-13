package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.LyricsCacheEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchLyricsOwnerTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var service: SearchService

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-lyrics-owner", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).build()
        service = SearchService(
            trackRepository = mockk(),
            albumRepository = mockk(),
            artistRepository = mockk(),
            playlistRepository = mockk(),
            folderRepository = mockk(),
            facetsRepository = mockk(),
            searchHistoryDao = mockk(),
            lyricsCacheDao = database.lyricsCacheDao(),
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `two versions within reach of one track go to the tracks closest to them`() = runTest {
        tracks(201_500, 200_000, 203_000)
        cached(200_000, 203_000)

        assertEquals(listOf(2L, 3L), foundTracks())
    }

    @Test
    fun `a track with a version of its own does not come up for the versionless text too`() = runTest {
        tracks(200_000)
        cached(0, 200_000)

        assertEquals(listOf(1L), foundTracks())
    }

    @Test
    fun `a versionless text belongs to a track no version fits`() = runTest {
        tracks(200_000, 300_000)
        cached(0, 200_000)

        assertEquals(listOf(1L, 2L), foundTracks())
    }

    @Test
    fun `a matching text that only another length reads is not shown for the track`() = runTest {
        tracks(200_000)
        cached(201_900)
        database.lyricsCacheDao().insertOrReplace(version(199_000).copy(plainLyrics = "Другие слова"))

        assertEquals(emptyList<Long>(), foundTracks())
    }

    private suspend fun foundTracks(): List<Long> = service.searchLyrics("закаты").map { it.trackId }.sorted()

    private suspend fun tracks(vararg durationsMs: Long) = durationsMs.forEachIndexed { index, durationMs ->
        val id = index + 1L
        database.trackDao().insert(
            TrackEntity(
                id = id,
                title = "Песня",
                artist = "Артист",
                duration = durationMs,
                filePath = "/music/$id.mp3",
                fileName = "$id.mp3",
                fileSize = 1L,
            ),
        )
    }

    private suspend fun cached(vararg durationsMs: Long) =
        database.lyricsCacheDao().insertAll(durationsMs.map { version(it) })

    private fun version(durationMs: Long) = LyricsCacheEntity(
        titleKey = "песня",
        artistKey = "артист",
        title = "Песня",
        artist = "Артист",
        durationMs = durationMs,
        plainLyrics = "Те же закаты",
        provider = "lrclib",
    )
}
