package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.MatchSource
import dev.loklifay.kitsu.domain.repository.SEARCH_LIMIT
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The order the search passes run in, and what stops them. Exactness has to win, the two fallbacks
 * must stay free for a query that already found something, and a track may only appear once.
 */
class TrackSearchPipelineTest {

    private val dao = mockk<TrackDao>()
    private lateinit var repository: TrackRepositoryImpl

    @BeforeEach
    fun setUp() {
        repository = TrackRepositoryImpl(dao, mockk(relaxed = true), mockk(relaxed = true), mockk())
        coEvery { dao.searchFts(any(), any()) } returns emptyList()
        coEvery { dao.searchGlob(any(), any(), any()) } returns emptyList()
    }

    @Test
    fun `a blank query never touches the database`() = runTest {
        assertTrue(repository.searchTracks("   ", SEARCH_LIMIT).isEmpty())
        coVerify(exactly = 0) { dao.searchFts(any(), any()) }
        coVerify(exactly = 0) { dao.searchGlob(any(), any(), any()) }
    }

    @Test
    fun `an exact hit is tagged exact and stops the fallbacks`() = runTest {
        coEvery { dao.searchFts("кино*", any()) } returns listOf(track(1, "Группа крови"))

        val hits = repository.searchTracks("кино", SEARCH_LIMIT)

        assertEquals(1, hits.size)
        assertEquals(MatchSource.EXACT, hits.single().source)
        coVerify(exactly = 0) { dao.searchGlob(any(), any(), any()) }
    }

    @Test
    fun `a layout hit keeps its own weight`() = runTest {
        coEvery { dao.searchFts("кино*", any()) } returns listOf(track(1, "Группа крови"))

        val hits = repository.searchTracks("rbyj", SEARCH_LIMIT)

        assertEquals(MatchSource.LAYOUT, hits.single().source)
    }

    @Test
    fun `a track found by two variants keeps the stronger one`() = runTest {
        coEvery { dao.searchFts("kino*", any()) } returns listOf(track(1, "Kino"))
        coEvery { dao.searchFts("кино*", any()) } returns listOf(track(1, "Kino"), track(2, "Кино"))

        val hits = repository.searchTracks("kino", SEARCH_LIMIT)

        assertEquals(listOf(1L, 2L), hits.map { it.track.id })
        assertEquals(MatchSource.EXACT, hits.first().source)
        assertEquals(MatchSource.TRANSLIT, hits.last().source)
    }

    @Test
    fun `the glob fallback only runs when the index found nothing`() = runTest {
        coEvery { dao.searchGlob(any(), any(), any()) } returns listOf(track(3, "Ёлка на снегу"))

        val hits = repository.searchTracks("елка", SEARCH_LIMIT)

        assertEquals(MatchSource.SUBSTRING, hits.single().source)
        coVerify(exactly = 1) { dao.searchGlob(any(), any(), any()) }
    }

    @Test
    fun `the typo retry is the last resort`() = runTest {
        coEvery { dao.searchFts("метал*", any()) } returns listOf(track(4, "Металлика"))

        val hits = repository.searchTracks("металика", SEARCH_LIMIT)

        assertEquals(MatchSource.TYPO, hits.single().source)
    }

    @Test
    fun `nothing anywhere gives an empty result, not an error`() = runTest {
        assertTrue(repository.searchTracks("несуществующее", SEARCH_LIMIT).isEmpty())
    }

    @Test
    fun `the limit is passed through to every pass`() = runTest {
        repository.searchTracks("кино", limit = 25)

        coVerify { dao.searchFts(any(), 25) }
        coVerify { dao.searchGlob(any(), 25, any()) }
    }

    private fun track(id: Long, title: String) = TrackEntity(
        id = id,
        title = title,
        artist = "Артист",
        duration = 1000,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1,
    )
}
