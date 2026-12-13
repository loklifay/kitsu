package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Tracks are added only to an ordinary playlist: a smart one's rows are replaced by its next refresh. */
class PlaylistAddTargetTest {

    private val dao = mockk<PlaylistDao>(relaxed = true) {
        coEvery { existingTrackIds(any()) } answers { firstArg() }
        coEvery { getMaxPosition(any()) } returns null
        coEvery { addTracksToPlaylist(any()) } answers { firstArg<List<*>>().indices.map { it + 100L } }
    }
    private val repository = PlaylistRepositoryImpl(dao, ImmediateTransactions, mockk(relaxed = true))

    @Test
    fun `tracks are added to an ordinary playlist`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns PlaylistEntity(id = 1, name = "Road trip")

        assertEquals(listOf(100L, 101L), repository.addTracksToPlaylist(1, listOf(10L, 11L)))
    }

    @Test
    fun `a smart playlist takes no added tracks`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns PlaylistEntity(id = 1, name = "Rock", isSmart = true)

        assertEquals(emptyList<Long>(), repository.addTracksToPlaylist(1, listOf(10L, 11L)))
        coVerify(exactly = 0) { dao.addTracksToPlaylist(any()) }
        coVerify(exactly = 0) { dao.refreshCounts(any(), any()) }
    }

    @Test
    fun `a playlist that is gone takes no added tracks`() = runTest {
        coEvery { dao.getByIdOnce(1) } returns null

        assertEquals(emptyList<Long>(), repository.addTracksToPlaylist(1, listOf(10L)))
        coVerify(exactly = 0) { dao.addTracksToPlaylist(any()) }
    }
}
