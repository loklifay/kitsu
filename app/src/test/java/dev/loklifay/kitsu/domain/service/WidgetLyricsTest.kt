package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.LyricsCacheDao
import dev.loklifay.kitsu.data.local.entity.LyricsCacheEntity
import dev.loklifay.kitsu.data.remote.api.LrclibApi
import dev.loklifay.kitsu.util.WallClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The widget cannot go online, so it shows only cached lyrics, and gets the LRC with its timestamps.
 */
class WidgetLyricsTest {

    private val dao = mockk<LyricsCacheDao>()
    private val service = LyricsService(mockk<LrclibApi>(), dao, WallClock { NOW_MS })

    @Test
    fun `synced lyrics keep their timestamps`() = runTest {
        val lrc = "[00:12.34]Первая строка\n[00:15.00]Вторая строка"
        cache(synced = lrc)

        assertEquals(lrc, service.cachedLyrics("Track", "Artist", DURATION_MS)?.syncedLyrics)
    }

    @Test
    fun `plain lyrics come back as they are`() = runTest {
        cache(plain = "Первая строка\nВторая строка")

        assertEquals("Первая строка\nВторая строка", service.cachedLyrics("Track", "Artist", DURATION_MS)?.plainLyrics)
    }

    @Test
    fun `an instrumental marker is a hit with no text`() = runTest {
        coEvery { dao.findVersions(any(), any()) } returns listOf(entity(instrumental = true))

        val cached = service.cachedLyrics("Track", "Artist", DURATION_MS)

        assertNull(cached?.syncedLyrics)
        assertNull(cached?.plainLyrics)
    }

    @Test
    fun `nothing cached means nothing to show`() = runTest {
        coEvery { dao.findVersions(any(), any()) } returns emptyList()

        assertNull(service.cachedLyrics("Track", "Artist", DURATION_MS))
    }

    @Test
    fun `the lookup key is trimmed and lowercased, matching how entries are written`() = runTest {
        coEvery { dao.findVersions(any(), any()) } returns emptyList()

        service.cachedLyrics("  Track  ", "ARTIST", DURATION_MS)

        coVerify { dao.findVersions("track", "artist") }
    }

    /** A live take of other length and an answer stored before versions are both passed over for this track's. */
    @Test
    fun `a track reads the answer of its own version`() = runTest {
        coEvery { dao.findVersions(any(), any()) } returns listOf(
            entity(plain = "Без версии").copy(durationMs = 0L),
            entity(plain = "Концерт").copy(durationMs = DURATION_MS + 60_000L),
            entity(plain = "Студия").copy(durationMs = DURATION_MS + 1_500L),
        )

        assertEquals("Студия", service.cachedLyrics("Track", "Artist", DURATION_MS)?.plainLyrics)
    }

    @Test
    fun `a version not cached yet falls back to the answer stored before versions`() = runTest {
        coEvery { dao.findVersions(any(), any()) } returns listOf(
            entity(plain = "Без версии").copy(durationMs = 0L),
            entity(plain = "Концерт").copy(durationMs = DURATION_MS + 60_000L),
        )

        assertEquals("Без версии", service.cachedLyrics("Track", "Artist", DURATION_MS)?.plainLyrics)
    }

    @Test
    fun `another version's answer alone is no answer for this one`() = runTest {
        coEvery { dao.findVersions(any(), any()) } returns
            listOf(entity(plain = "Концерт").copy(durationMs = DURATION_MS + 60_000L))

        assertNull(service.cachedLyrics("Track", "Artist", DURATION_MS))
    }

    private fun cache(plain: String? = null, synced: String? = null) {
        coEvery { dao.findVersions(any(), any()) } returns listOf(entity(plain = plain, synced = synced))
    }

    private fun entity(plain: String? = null, synced: String? = null, instrumental: Boolean = false) =
        LyricsCacheEntity(
            titleKey = "track",
            artistKey = "artist",
            title = "Track",
            artist = "Artist",
            syncedLyrics = synced,
            plainLyrics = plain,
            provider = "lrclib",
            isInstrumental = instrumental,
        )

    private companion object {
        const val NOW_MS = 1_700_000_000_000L
        const val DURATION_MS = 200_000L
    }
}
