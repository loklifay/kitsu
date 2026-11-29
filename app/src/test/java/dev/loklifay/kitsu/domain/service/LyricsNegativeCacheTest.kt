package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.LyricsCacheAnswer
import dev.loklifay.kitsu.data.local.dao.LyricsCacheDao
import dev.loklifay.kitsu.data.local.entity.LyricsCacheEntity
import dev.loklifay.kitsu.data.remote.api.LrclibApi
import dev.loklifay.kitsu.util.WallClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A row saying "no provider has this text" is not the same as no row at all. Reading both as
 * "nothing cached" would send every track back to LRCLIB on every open, twice.
 */
class LyricsNegativeCacheTest {

    private var now = CACHED_AT + 1_000L

    private val dao = mockk<LyricsCacheDao>(relaxed = true)
    private val api = mockk<LrclibApi>(relaxed = true)
    private val service = LyricsService(api, dao, WallClock { now })

    @Test
    fun `a fresh not-found marker keeps the request off the network`() = runTest {
        coEvery { dao.findVersions(any(), any()) } returns listOf(notFoundMarker())

        assertNull(service.fetchLyrics("Track", "Artist"))

        coVerify(exactly = 0) { api.getLyrics(any(), any(), any(), any()) }
        coVerify(exactly = 0) { api.searchLyrics(any(), any(), any(), any()) }
    }

    @Test
    fun `a day-old not-found marker is asked about again`() = runTest {
        now = CACHED_AT + DAY_MS + 1
        coEvery { dao.findVersions(any(), any()) } returns listOf(notFoundMarker())

        service.fetchLyrics("Track", "Artist")

        coVerify(exactly = 1) { api.getLyrics(any(), any(), any(), any()) }
    }

    @Test
    fun `the marker expires exactly a day after it was written`() {
        assertFalse(isStaleNotFound(CACHED_AT, CACHED_AT + DAY_MS))
        assertTrue(isStaleNotFound(CACHED_AT, CACHED_AT + DAY_MS + 1))
    }

    @Test
    fun `refreshing one track deletes only its own version and the versionless row`() = runTest {
        service.clearCache("  Track  ", "ARTIST", durationMs = 200_000L)

        coVerify(exactly = 1) { dao.deleteVersion("track", "artist", 0L, 0L) }
        coVerify(exactly = 1) { dao.deleteVersion("track", "artist", 198_000L, 202_000L) }
        coVerify(exactly = 2) { dao.deleteVersion(any(), any(), any(), any()) }
    }

    @Test
    fun `the library pass asks again only about stale markers`() = runTest {
        now = CACHED_AT + DAY_MS + 1
        coEvery { dao.getAnswers() } returns listOf(
            LyricsCacheAnswer("stale", "artist", 0L, CACHED_AT, isNotFound = true),
            LyricsCacheAnswer("fresh", "artist", 0L, now, isNotFound = true),
            LyricsCacheAnswer("found", "artist", 200_000L, CACHED_AT, isNotFound = false),
        )

        assertEquals(
            mapOf(("fresh" to "artist") to listOf(0L), ("found" to "artist") to listOf(200_000L)),
            service.answeredVersions(),
        )
    }

    private fun notFoundMarker() = LyricsCacheEntity(
        titleKey = "track",
        artistKey = "artist",
        title = "Track",
        artist = "Artist",
        syncedLyrics = null,
        plainLyrics = null,
        provider = "none",
        isInstrumental = false,
        cachedAt = CACHED_AT,
    )

    private companion object {
        const val CACHED_AT = 1_700_000_000_000L
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
