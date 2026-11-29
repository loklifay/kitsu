package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.LyricsCacheDao
import dev.loklifay.kitsu.data.local.dao.SearchHistoryDao
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.LibraryFacetsRepository
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A query naming a composer puts them above the results of "all", and only there; before a query, the biggest ones. */
class SearchComposerResultTest {

    private val bach = ComposerWithCount(
        name = "J. S. Bach",
        sortName = "Bach, Johann Sebastian",
        trackCount = 12,
        spellings = listOf("Bach", "J. S. Bach"),
    )
    private val gounod = ComposerWithCount("Charles Gounod", sortName = null, trackCount = 2)
    private val handel = ComposerWithCount("Handel", sortName = null, trackCount = 30)
    private val mozart = ComposerWithCount("Mozart", sortName = null, trackCount = 7)
    private val trackRepository = mockk<TrackRepository>(relaxed = true) {
        every { searchMatches(any(), any(), any()) } returns flowOf(emptyList())
        every { getComposersWithCount() } returns flowOf(listOf(bach, gounod, handel, mozart))
    }
    private val service = SearchService(
        trackRepository = trackRepository,
        albumRepository = mockk<AlbumRepository> { every { search(any()) } returns flowOf(emptyList()) },
        artistRepository = mockk<ArtistRepository> { every { search(any()) } returns flowOf(emptyList()) },
        playlistRepository = mockk<PlaylistRepository> { every { search(any()) } returns flowOf(emptyList()) },
        folderRepository = mockk<FolderRepository> { every { search(any()) } returns flowOf(emptyList()) },
        facetsRepository = mockk<LibraryFacetsRepository>(relaxed = true),
        searchHistoryDao = mockk<SearchHistoryDao>(relaxed = true),
        lyricsCacheDao = mockk<LyricsCacheDao>(relaxed = true) { every { observeSearchInputs() } returns flowOf(0) },
    )

    @Test
    fun `a composer's name finds them in any spelling`() = runTest {
        val results = service.search("Bach").first()

        assertEquals(bach, results.composer)
        assertEquals(false, results.isEmpty)
    }

    @Test
    fun `a narrowed search and a partial name find no composer`() = runTest {
        assertNull(service.search("Bach", SearchFilter.TRACKS).first().composer)
        assertNull(service.search("Ba").first().composer)
    }

    @Test
    fun `the composers with the most tracks come first, up to the limit`() = runTest {
        assertEquals(listOf(handel, bach, mozart), service.getPopularComposers().first())
    }
}
