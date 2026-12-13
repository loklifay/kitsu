package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.LyricsCacheEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.util.WallClock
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
class LyricsCacheBatchTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var service: LyricsService

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-lyrics-batch", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).build()
        service = LyricsService(mockk(relaxed = true), database.lyricsCacheDao(), WallClock { NOW_MS })
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `each track reads the version of its length and its artist`() = runTest {
        val dao = database.lyricsCacheDao()
        dao.insertOrReplace(cached("песня", "кино", STUDIO_MS, "Студия"))
        dao.insertOrReplace(cached("песня", "кино", LIVE_MS, "Концерт"))
        dao.insertOrReplace(cached("песня", "другие", STUDIO_MS, "Кавер"))
        dao.insertOrReplace(cached("нет текста", "кино", STUDIO_MS, null))
        val tracks = listOf(
            track(1, "Песня", "Кино", STUDIO_MS + 1_000),
            track(2, "ПЕСНЯ", "Кино", LIVE_MS),
            track(3, "Песня", "Другие", STUDIO_MS),
            track(4, "Песня", "Кино", LIVE_MS * 2),
            track(5, "Нет текста", "Кино", STUDIO_MS),
            track(6, "Неизвестная", "Кино", STUDIO_MS),
        )

        val found = service.cachedLyricsOf(tracks)

        assertEquals(mapOf(1L to "Студия", 2L to "Концерт", 3L to "Кавер"), found.mapValues { it.value.plainLyrics })
        for (track in tracks) {
            assertEquals(service.cachedLyrics(track.title, track.artist, track.duration), found[track.id])
        }
    }

    private fun cached(titleKey: String, artistKey: String, durationMs: Long, text: String?) = LyricsCacheEntity(
        titleKey = titleKey,
        artistKey = artistKey,
        title = titleKey,
        artist = artistKey,
        durationMs = durationMs,
        plainLyrics = text,
        provider = LyricsService.PROVIDER_LRCLIB,
        cachedAt = NOW_MS,
    )

    private fun track(id: Long, title: String, artist: String, durationMs: Long) = TrackEntity(
        id = id,
        title = title,
        artist = artist,
        duration = durationMs,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1L,
    )

    private companion object {
        const val NOW_MS = 10_000L
        const val STUDIO_MS = 200_000L
        const val LIVE_MS = 260_000L
    }
}
