package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * A filtered page holds only rows of that lyrics status, and its cursor stands on the last row read, so the next
 * page neither skips nor repeats one. A cursor the server did not give out is refused.
 */
class WifiApiTracksTest {

    private val library = (1L..9L).map { id ->
        TrackEntity(
            id = id,
            title = "Song $id",
            artist = "Artist",
            duration = 200_000,
            filePath = "/music/$id.mp3",
            fileName = "$id.mp3",
            fileSize = 5,
            titleKey = "song $id",
        )
    }
    private val trackDao = mockk<TrackDao> {
        coEvery { getTracksInDurationRangePage(any(), any(), any(), any(), any(), any()) } answers {
            val afterKey = arg<String>(3)
            val afterId = arg<Long>(4)
            library.filter { it.titleKey > afterKey || (it.titleKey == afterKey && it.id > afterId) }.take(arg(5))
        }
    }
    private val preferences = mockk<UserPreferencesRepository> {
        every { scannerPreferences } returns flowOf(ScannerPreferences())
    }

    /** Every third track has synced lyrics. */
    private val lyrics = mockk<WifiApiLyrics> {
        coEvery { statusesOf(any()) } answers {
            firstArg<List<TrackEntity>>().associate { track ->
                track.id to if (track.id % 3 == 0L) SYNCED else ApiLyricsStatus.MISSING
            }
        }
    }

    @Test
    fun `filtered pages walk the whole library once`() = runTest {
        val tracks = tracks()

        val first = tracks.page(cursor = null, limit = 2, includeHidden = false, filter = LyricsFilter.SYNCED)
        val second = tracks.page(cursor = first?.next, limit = 2, includeHidden = false, filter = LyricsFilter.SYNCED)

        assertEquals(listOf(3L, 6L), first?.tracks?.map { it.id })
        assertEquals(mapOf(3L to SYNCED, 6L to SYNCED), first?.statuses)
        assertEquals(listOf(9L), second?.tracks?.map { it.id })
        assertNull(second?.next)
    }

    @Test
    fun `an unfiltered page carries no status`() = runTest {
        val page = tracks().page(cursor = null, limit = 4, includeHidden = false, filter = null)

        assertEquals(listOf(1L, 2L, 3L, 4L), page?.tracks?.map { it.id })
        assertEquals(emptyMap<Long, ApiLyricsStatus>(), page?.statuses)
    }

    @Test
    fun `a page that keeps every row reads and checks no more rows than it returns`() = runTest {
        val tracks = tracks()

        val first = tracks.page(cursor = null, limit = 1, includeHidden = false, filter = LyricsFilter.ANY)
        val second = tracks.page(cursor = first?.next, limit = 1, includeHidden = false, filter = LyricsFilter.ANY)

        assertEquals(listOf(1L, 2L), listOf(first, second).flatMap { it?.tracks.orEmpty() }.map { it.id })
        coVerify(exactly = 1) { lyrics.statusesOf(match { rows -> rows.map { it.id } == listOf(1L) }) }
        coVerify(exactly = 1) { lyrics.statusesOf(match { rows -> rows.map { it.id } == listOf(2L) }) }
    }

    @Test
    fun `a filtered page reads in growing steps and stops at the budget`() = runTest {
        val fetched = mutableListOf<Int>()
        coEvery { trackDao.getTracksInDurationRangePage(any(), any(), any(), any(), any(), any()) } answers {
            fetched += arg<Int>(5)
            val from = arg<Long>(4).coerceAtLeast(0L) + 1
            (from until from + arg<Int>(5)).map { library.first().copy(id = it, titleKey = "") }
        }

        val page = tracks().page(cursor = null, limit = 1, includeHidden = false, filter = LyricsFilter.PLAIN)

        assertEquals(emptyList<Long>(), page?.tracks?.map { it.id })
        assertEquals(WifiApiTracks.encodeCursor(WifiApiTracks.Position("", 5_000L)), page?.next)
        assertEquals(listOf(50, 100, 200, 400, 500), fetched.take(5))
        assertEquals(WifiApiTracks.SCAN_BUDGET, fetched.sum())
    }

    @Test
    fun `a cursor survives the trip and garbage is refused`() = runTest {
        val position = WifiApiTracks.Position("song: with a colon", 42L)

        assertEquals(position, WifiApiTracks.decodeCursor(WifiApiTracks.encodeCursor(position)))
        assertNull(WifiApiTracks.decodeCursor("not base64!"))
        assertNull(tracks().page(cursor = "bm9uZQ", limit = 2, includeHidden = false, filter = null))
    }

    private fun TestScope.tracks() =
        WifiApiTracks(trackDao, mockk(), mockk(), preferences, lyrics, StandardTestDispatcher(testScheduler))

    private companion object {
        val SYNCED = ApiLyricsStatus(LyricsState.SYNCED, LyricsOrigin.USER)
    }
}
