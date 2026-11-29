package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.LyricsCacheDao
import dev.loklifay.kitsu.data.local.dao.SearchHistoryDao
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.LibraryFacetsRepository
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * Saving a search is one insert that ignores the unique `query` conflict (-1 means "searched again"),
 * and must never replace the row, or the `frequency` suggestions are ranked by would reset.
 */
class SearchHistoryWriteTest {

    private val historyDao = mockk<SearchHistoryDao>(relaxed = true)
    private val service = SearchService(
        trackRepository = mockk<TrackRepository>(relaxed = true),
        albumRepository = mockk<AlbumRepository>(relaxed = true),
        artistRepository = mockk<ArtistRepository>(relaxed = true),
        playlistRepository = mockk<PlaylistRepository>(relaxed = true),
        folderRepository = mockk<FolderRepository>(relaxed = true),
        facetsRepository = mockk<LibraryFacetsRepository>(relaxed = true),
        searchHistoryDao = historyDao,
        lyricsCacheDao = mockk<LyricsCacheDao>(relaxed = true),
    )

    @Test
    fun `a new query is written once and its frequency left alone`() = runTest {
        coEvery { historyDao.insert(any()) } returns 1L

        service.saveSearch("  kavinsky  ")

        // Not equality on the entity: searchedAt is stamped from the clock at construction.
        coVerify(exactly = 1) { historyDao.insert(match { it.query == "kavinsky" }) }
        coVerify(exactly = 0) { historyDao.incrementFrequency(any(), any()) }
    }

    @Test
    fun `a query already in the history has its frequency bumped instead`() = runTest {
        coEvery { historyDao.insert(any()) } returns -1L

        service.saveSearch("kavinsky")

        coVerify(exactly = 1) { historyDao.incrementFrequency("kavinsky", any()) }
    }

    @Test
    fun `a blank query is not history`() = runTest {
        service.saveSearch("   ")

        coVerify(exactly = 0) { historyDao.insert(any()) }
        coVerify(exactly = 0) { historyDao.trimOldEntries(any()) }
    }
}
