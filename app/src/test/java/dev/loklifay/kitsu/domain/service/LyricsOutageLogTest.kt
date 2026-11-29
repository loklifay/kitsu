package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.LyricsCacheDao
import dev.loklifay.kitsu.data.remote.api.LrclibApi
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.WallClock
import io.mockk.coEvery
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * The library pass asks LRCLIB twice per track, so an outage must not fill the log screen with one
 * warning per request. It gets one warning, and the next outage after an answer gets its own.
 */
class LyricsOutageLogTest {

    private val warnings = mutableListOf<String>()
    private val api = mockk<LrclibApi>()
    private val dao = mockk<LyricsCacheDao>(relaxed = true)
    private val service = LyricsService(api, dao, WallClock { 0L })

    @BeforeEach
    fun setUp() {
        coEvery { dao.findVersions(any(), any()) } returns emptyList()
        KitsuLog.installSink { _, _, _, message, _ -> warnings += message }
    }

    @AfterEach
    fun tearDown() = KitsuLog.installSink { _, _, _, _, _ -> }

    @Test
    fun `an outage is reported once however many lookups fail`() = runTest {
        unreachable()

        repeat(3) { service.fetchLyrics("Track $it", "Artist") }

        assertEquals(1, warnings.size)
    }

    @Test
    fun `a not-found answer ends the outage, so the next one is reported again`() = runTest {
        unreachable()
        service.fetchLyrics("One", "Artist")

        coEvery { api.getLyrics(any(), any(), any(), any()) } throws notFound()
        coEvery { api.searchLyrics(any(), any(), any(), any()) } returns emptyList()
        service.fetchLyrics("Two", "Artist")

        unreachable()
        service.fetchLyrics("Three", "Artist")

        assertEquals(2, warnings.size)
    }

    private fun unreachable() {
        coEvery { api.getLyrics(any(), any(), any(), any()) } throws IOException("offline")
        coEvery { api.searchLyrics(any(), any(), any(), any()) } throws IOException("offline")
    }

    private fun notFound() = HttpException(Response.error<Any>(404, "".toResponseBody()))
}
