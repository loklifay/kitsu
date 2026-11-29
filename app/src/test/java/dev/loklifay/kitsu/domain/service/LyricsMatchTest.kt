package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.LyricsCacheDao
import dev.loklifay.kitsu.data.remote.api.LrclibApi
import dev.loklifay.kitsu.data.remote.api.LrclibResponse
import dev.loklifay.kitsu.util.WallClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * Which LRCLIB answer becomes a track's lyrics. LRCLIB matches an album letter for letter, and a
 * search returns every upload of a song — live cuts and remixes carry their own timestamps.
 */
class LyricsMatchTest {

    private val dao = mockk<LyricsCacheDao>(relaxed = true) {
        coEvery { findVersions(any(), any()) } returns emptyList()
    }
    private val api = mockk<LrclibApi>()
    private val service = LyricsService(api, dao, WallClock { NOW })

    @Test
    fun `an album that does not match is dropped before giving up on the exact match`() = runTest {
        coEvery { api.getLyrics(TITLE, ARTIST, "Deluxe Edition", DURATION_SEC) } throws notFound()
        coEvery { api.getLyrics(TITLE, ARTIST, null, DURATION_SEC) } returns upload(synced = SYNCED)

        val result = service.fetchLyrics(TITLE, ARTIST, "Deluxe Edition", DURATION_MS)

        assertEquals(SYNCED, result?.syncedLyrics)
        coVerify(exactly = 0) { api.searchLyrics(any(), any(), any(), any()) }
    }

    @Test
    fun `plain text from the exact match gives way to a synced upload of the same length`() = runTest {
        coEvery { api.getLyrics(any(), any(), any(), any()) } returns upload(plain = PLAIN)
        coEvery { api.searchLyrics(TITLE, ARTIST, null, null) } returns listOf(upload(synced = SYNCED))

        assertEquals(SYNCED, service.fetchLyrics(TITLE, ARTIST, durationMs = DURATION_MS)?.syncedLyrics)
    }

    @Test
    fun `plain text from the exact match stays when no synced upload turns up`() = runTest {
        coEvery { api.getLyrics(any(), any(), any(), any()) } returns upload(plain = PLAIN)
        coEvery { api.searchLyrics(any(), any(), any(), any()) } returns listOf(upload(plain = "other"))

        assertEquals(PLAIN, service.fetchLyrics(TITLE, ARTIST, durationMs = DURATION_MS)?.plainLyrics)
    }

    @Test
    fun `a synced upload of another length lends only its plain text`() {
        val live = upload(synced = SYNCED, plain = PLAIN, duration = DURATION_SEC + 40.0)

        val result = pickSearchMatch(listOf(live), DURATION_SEC)

        assertNull(result?.syncedLyrics)
        assertEquals(PLAIN, result?.plainLyrics)
    }

    @Test
    fun `the closest upload wins among those within the tolerance`() {
        val near = upload(synced = "near", duration = DURATION_SEC + 1.0)
        val nearer = upload(synced = "nearer", duration = DURATION_SEC + 0.2)

        assertEquals("nearer", pickSearchMatch(listOf(near, nearer), DURATION_SEC)?.syncedLyrics)
    }

    @Test
    fun `without a length of its own the track takes the first synced upload`() {
        val plain = upload(plain = PLAIN)
        val synced = upload(synced = SYNCED, duration = 500.0)

        assertEquals(SYNCED, pickSearchMatch(listOf(plain, synced), durationSec = null)?.syncedLyrics)
    }

    @Test
    fun `an instrumental answer is an answer`() {
        val result = pickSearchMatch(listOf(upload(instrumental = true)), DURATION_SEC)

        assertTrue(result?.isInstrumental == true)
    }

    @Test
    fun `a length LRCLIB would refuse is not sent`() {
        assertNull(lrclibDurationSeconds(400L))
        assertNull(lrclibDurationSeconds(3_601_000L))
        assertEquals(DURATION_SEC, lrclibDurationSeconds(DURATION_MS))
    }

    @Test
    fun `nothing is remembered as missing while one of the requests went unanswered`() = runTest {
        coEvery { api.getLyrics(any(), any(), any(), any()) } throws notFound()
        coEvery { api.searchLyrics(any(), any(), any(), any()) } throws IOException("offline")

        assertNull(service.fetchLyrics(TITLE, ARTIST, "Album", DURATION_MS))

        coVerify(exactly = 0) { dao.replaceVersion(any(), any(), any()) }
    }

    private fun upload(
        synced: String? = null,
        plain: String? = null,
        duration: Double? = DURATION_SEC.toDouble(),
        instrumental: Boolean = false,
    ) = LrclibResponse(
        id = 1,
        trackName = TITLE,
        artistName = ARTIST,
        duration = duration,
        instrumental = instrumental,
        plainLyrics = plain,
        syncedLyrics = synced,
    )

    private fun notFound() = HttpException(Response.error<Any>(404, "".toResponseBody()))

    private companion object {
        const val NOW = 1_700_000_000_000L
        const val TITLE = "Song"
        const val ARTIST = "Artist"
        const val DURATION_MS = 215_400L
        const val DURATION_SEC = 215
        const val SYNCED = "[00:01.00]line"
        const val PLAIN = "line"
    }
}
