package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.LyricsCacheEntity
import dev.loklifay.kitsu.util.WallClock
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Undoing a picked LRCLIB result puts back the version's cached answer, so the next load reads it again. */
@RunWith(RobolectricTestRunner::class)
class LyricsPickUndoTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var service: LyricsService

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-lyrics-pick", ".db").also { it.delete() }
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
    fun `undoing a pick puts the replaced answer back, in the full-text index too`() = runTest {
        database.lyricsCacheDao().insertOrReplace(cached("[00:05.00]Старый текст"))

        val picked =
            service.selectSearchResult("Song", "Artist", null, DURATION_MS + 500, pick("[00:05.00]Новый текст"))
        service.restoreVersion(picked.replaced)

        assertEquals("[00:05.00]Старый текст", service.cachedLyrics("Song", "Artist", DURATION_MS)?.syncedLyrics)
        assertEquals(CACHED_AT, database.lyricsCacheDao().findVersions("song", "artist").single().cachedAt)
        assertEquals(1, database.lyricsCacheDao().searchFts("старый", limit = 10).size)
        assertEquals(0, database.lyricsCacheDao().searchFts("новый", limit = 10).size)
    }

    @Test
    fun `undoing a pick for a version with no answer leaves it unanswered, other versions untouched`() = runTest {
        database.lyricsCacheDao().insertOrReplace(cached("[00:05.00]Концерт").copy(durationMs = LIVE_DURATION_MS))

        val picked = service.selectSearchResult("Song", "Artist", null, DURATION_MS, pick("[00:05.00]Новый текст"))
        service.restoreVersion(picked.replaced)

        assertNull(service.cachedLyrics("Song", "Artist", DURATION_MS))
        assertEquals("[00:05.00]Концерт", service.cachedLyrics("Song", "Artist", LIVE_DURATION_MS)?.syncedLyrics)
    }

    private fun cached(lrc: String) = LyricsCacheEntity(
        titleKey = "song",
        artistKey = "artist",
        title = "Song",
        artist = "Artist",
        durationMs = DURATION_MS,
        syncedLyrics = lrc,
        provider = LyricsService.PROVIDER_LRCLIB,
        cachedAt = CACHED_AT,
    )

    private fun pick(lrc: String) = LyricsSearchResult(
        id = 1,
        trackName = "Song",
        artistName = "Artist",
        syncedLyrics = lrc,
        provider = LyricsService.PROVIDER_LRCLIB,
    )

    private companion object {
        const val NOW_MS = 10_000L
        const val CACHED_AT = 5_000L
        const val DURATION_MS = 200_000L
        const val LIVE_DURATION_MS = 260_000L
    }
}
