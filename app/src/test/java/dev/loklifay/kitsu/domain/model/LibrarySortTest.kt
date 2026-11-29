package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A tab's stored order survives a round trip, and anything unreadable falls back instead of failing. */
class LibrarySortTest {

    private val default = LibrarySort(TrackSortMode.TITLE, SortDirection.ASCENDING)

    @Test
    fun `an order reads back as written`() {
        val sort = LibrarySort(TrackSortMode.DATE_ADDED, SortDirection.ASCENDING)

        assertEquals(sort, LibrarySort.decode(sort.encode(), default))
    }

    @Test
    fun `nothing stored, a removed mode or garbage gives the default`() {
        assertEquals(default, LibrarySort.decode(null, default))
        assertEquals(default, LibrarySort.decode("", default))
        assertEquals(default, LibrarySort.decode("RATING:DESCENDING", default))
        assertEquals(default, LibrarySort.decode("TITLE:SIDEWAYS", default))
    }
}
