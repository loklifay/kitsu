package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Filters run in SQL before the limit: applied afterwards, a genre matching only the least played would vanish. */
@RunWith(RobolectricTestRunner::class)
class SearchFiltersQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var tracks: TrackRepositoryImpl
    private lateinit var facets: LibraryFacetsRepositoryImpl

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-search-filters", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        tracks = TrackRepositoryImpl(database.trackDao(), mockk(relaxed = true), database.trackStatsDao(), mockk())
        facets = LibraryFacetsRepositoryImpl(database.trackDao())
        database.trackDao().insertAll(
            listOf(
                track(1, "Night Drive", genre = "Pop", year = 2011),
                track(2, "Night Call", genre = "Pop", year = 2010),
                track(3, "Night Moves", genre = "Synthwave", year = 1985, durationMs = 400_000),
                track(4, "Ёлка ночью", genre = "Шансон", year = 2001),
                track(5, "Day", genre = null, year = null),
            ),
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a filter narrows the search before its limit`() = runTest {
        val filters = AdvancedSearchFilters(genres = setOf("Synthwave"))

        val hits = tracks.searchTracks("night", limit = 1, filters = filters)

        assertEquals(listOf(3L), hits.map { it.track.id })
    }

    @Test
    fun `no genre chosen means any genre, not none`() = runTest {
        assertEquals(3, facets.countMatches("night", AdvancedSearchFilters()))
    }

    @Test
    fun `the count goes past the list's limit and follows every filter`() = runTest {
        assertEquals(3, tracks.searchTracks("night", limit = 10).size)
        assertEquals(2, facets.countMatches("night", AdvancedSearchFilters(yearRange = 2000..2020)))
        assertEquals(
            1,
            facets.countMatches("night", AdvancedSearchFilters(durationRangeMs = 300_000L..500_000L)),
        )
        assertEquals(0, facets.countMatches("   ", AdvancedSearchFilters()))
    }

    /** "елка" reaches «Ёлка» only through the GLOB fallback, which must carry the filters too. */
    @Test
    fun `the fallback pass is filtered like the index pass`() = runTest {
        assertEquals(1, facets.countMatches("елка", AdvancedSearchFilters(genres = setOf("Шансон"))))
        assertEquals(0, facets.countMatches("елка", AdvancedSearchFilters(genres = setOf("Pop"))))
        assertEquals(
            listOf(4L),
            tracks.searchTracks("елка", limit = 10, filters = AdvancedSearchFilters(yearRange = 2001..2001))
                .map { it.track.id },
        )
    }

    @Test
    fun `the year range spans the library's tagged years`() = runTest {
        assertEquals(1985..2011, facets.observeYearRange().first())

        database.trackDao().deleteByIds(listOf(1L, 2L, 3L, 4L))

        assertNull(facets.observeYearRange().first())
    }

    private fun track(id: Long, title: String, genre: String?, year: Int?, durationMs: Long = 200_000) = TrackEntity(
        id = id,
        title = title,
        artist = "Various",
        genre = genre,
        year = year,
        duration = durationMs,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1,
    )
}
