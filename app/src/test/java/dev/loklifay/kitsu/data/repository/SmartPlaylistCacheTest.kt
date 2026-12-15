package dev.loklifay.kitsu.data.repository

import androidx.sqlite.db.SupportSQLiteQuery
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The DAO's raw query is stubbed; [SmartPlaylistQueryTest] covers what the rules' SQL selects. */
class SmartPlaylistCacheTest {

    private val dao = mockk<PlaylistDao>(relaxed = true) {
        coEvery { existingTrackIds(any()) } answers { firstArg() }
    }
    private val repository = PlaylistRepositoryImpl(dao, ImmediateTransactions, mockk(relaxed = true))

    private val rockRules = """
        {"rules":[{"field":"GENRE","operator":"EQUALS","value":"Rock"}],
         "combinator":"AND","sortField":"TITLE","sortAscending":true}
    """.trimIndent()

    private fun smartPlaylist(id: Long, rules: String? = null) =
        PlaylistEntity(id = id, name = "Smart $id", isSmart = true, smartRules = rules)

    @Test
    fun `refresh stores the matching tracks in rule order`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns smartPlaylist(1, rockRules)
        // The statement orders the rows, so the stub hands them back in that order.
        coEvery { dao.querySmartIds(any()) } returns listOf(12L, 10L)
        val entries = slot<List<PlaylistTrackEntity>>()

        val result = repository.refreshSmartPlaylist(1)

        coVerify { dao.replaceTracks(1, capture(entries)) }
        assertEquals(listOf(12L, 10L), entries.captured.map { it.trackId })
        assertEquals(listOf(0, 1), entries.captured.map { it.position })
        assertEquals(listOf(12L, 10L), result)
    }

    @Test
    fun `a copy of the list on screen takes its tracks without running the rules again`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns smartPlaylist(1, rockRules)
        coEvery { dao.insert(any()) } returns 2L
        val entries = slot<List<PlaylistTrackEntity>>()

        repository.convertSmartToRegular(1, "Copy", listOf(11L, 10L))

        coVerify { dao.addTracksToPlaylist(capture(entries)) }
        assertEquals(listOf(11L, 10L), entries.captured.map { it.trackId })
        coVerify(exactly = 0) { dao.querySmartIds(any()) }
    }

    @Test
    fun `a track deleted after the rules were evaluated is left out of the stored result`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns smartPlaylist(1, rockRules)
        coEvery { dao.querySmartIds(any()) } returns listOf(12L, 10L, 11L)
        coEvery { dao.existingTrackIds(any()) } returns listOf(12L, 11L)
        val entries = slot<List<PlaylistTrackEntity>>()

        val result = repository.refreshSmartPlaylist(1)

        coVerify { dao.replaceTracks(1, capture(entries)) }
        assertEquals(listOf(12L, 11L), entries.captured.map { it.trackId })
        assertEquals(listOf(0, 1), entries.captured.map { it.position })
        assertEquals(listOf(12L, 11L), result)
    }

    @Test
    fun `a new smart playlist stores only the evaluated tracks that are still in the library`() = runTest {
        coEvery { dao.insert(any()) } returns 5L
        coEvery { dao.querySmartIds(any()) } returns listOf(12L, 10L)
        coEvery { dao.existingTrackIds(any()) } returns listOf(10L)
        val entries = slot<List<PlaylistTrackEntity>>()

        repository.createSmartPlaylist("Rock", SmartPlaylistRuleGroup())

        coVerify { dao.replaceTracks(5, capture(entries)) }
        assertEquals(listOf(10L), entries.captured.map { it.trackId })
    }

    @Test
    fun `refresh updates the count and duration without touching updated_at`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns smartPlaylist(1, rockRules)
        coEvery { dao.querySmartIds(any()) } returns listOf(10L)

        repository.refreshSmartPlaylist(1)

        coVerify { dao.refreshCountsQuietly(1) }
        coVerify(exactly = 0) { dao.refreshCounts(any(), any()) }
    }

    @Test
    fun `each smart playlist is refreshed with its own query`() = runTest {
        coEvery { dao.getSmartPlaylistsList() } returns listOf(
            smartPlaylist(1, rockRules),
            smartPlaylist(2, rockRules),
        )
        coEvery { dao.getByIdOnce(1) } returns smartPlaylist(1, rockRules)
        coEvery { dao.getByIdOnce(2) } returns smartPlaylist(2, rockRules)
        val queries = mutableListOf<SupportSQLiteQuery>()
        coEvery { dao.querySmartIds(capture(queries)) } returns listOf(10L)

        repository.refreshAllSmartPlaylists()

        assertEquals(2, queries.size)
        assertTrue(queries.all { it.sql.startsWith("SELECT tracks.id FROM tracks LEFT JOIN track_stats") })
        coVerify(exactly = 1) { dao.replaceTracks(1, any()) }
        coVerify(exactly = 1) { dao.replaceTracks(2, any()) }
    }

    @Test
    fun `a result identical to the stored one is not written again`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns smartPlaylist(1, rockRules)
        coEvery { dao.querySmartIds(any()) } returns listOf(12L, 10L)
        coEvery { dao.getTrackIdsForPlaylist(1) } returns listOf(12L, 10L)

        repository.refreshSmartPlaylist(1)

        // A refresh runs on launch and after every scan; rewriting the rows would re-emit
        // playlist_tracks on every screen watching it.
        coVerify(exactly = 0) { dao.replaceTracks(any(), any()) }
        coVerify(exactly = 0) { dao.refreshCountsQuietly(any()) }
    }

    @Test
    fun `a reordered result is written, because position is what the playlist plays in`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns smartPlaylist(1, rockRules)
        coEvery { dao.querySmartIds(any()) } returns listOf(12L, 10L)
        coEvery { dao.getTrackIdsForPlaylist(1) } returns listOf(10L, 12L)

        repository.refreshSmartPlaylist(1)

        coVerify(exactly = 1) { dao.replaceTracks(1, any()) }
    }

    @Test
    fun `rules edited while the old ones were evaluated keep the result stored for the new ones`() = runTest {
        val jazzRules = rockRules.replace("Rock", "Jazz")
        coEvery { dao.getByIdOnce(1) } returnsMany listOf(smartPlaylist(1, rockRules), smartPlaylist(1, jazzRules))
        coEvery { dao.querySmartIds(any()) } returns listOf(12L, 10L)
        coEvery { dao.getTrackIdsForPlaylist(1) } returns listOf(30L)

        val result = repository.refreshSmartPlaylist(1)

        assertEquals(listOf(30L), result)
        coVerify(exactly = 0) { dao.replaceTracks(any(), any()) }
    }

    @Test
    fun `a playlist deleted while its rules were evaluated gets no rows`() = runTest {
        coEvery { dao.getSmartPlaylistsList() } returns listOf(smartPlaylist(1, rockRules))
        coEvery { dao.getByIdOnce(1) } returns null
        coEvery { dao.querySmartIds(any()) } returns listOf(12L, 10L)

        repository.refreshAllSmartPlaylists()

        coVerify(exactly = 0) { dao.replaceTracks(any(), any()) }
        coVerify(exactly = 0) { dao.refreshCountsQuietly(any()) }
    }

    @Test
    fun `a playlist with unreadable rules is left alone`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns smartPlaylist(1, "{not json")

        val result = repository.refreshSmartPlaylist(1)

        assertEquals(emptyList<Long>(), result)
        coVerify(exactly = 0) { dao.replaceTracks(any(), any()) }
    }

    @Test
    fun `nothing is queried when there are no smart playlists`() = runTest {
        coEvery { dao.getSmartPlaylistsList() } returns emptyList()

        repository.refreshAllSmartPlaylists()

        coVerify(exactly = 0) { dao.querySmartIds(any()) }
    }
}
