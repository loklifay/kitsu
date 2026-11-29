package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A queue found by searching remembers the query, so "Playing from" can lead back to it after a restart. */
class PlaybackSourceTest {

    @Test
    fun `a query with spaces survives the stored queue`() {
        val source = PlaybackSource.search("  paper lanterns ")

        assertEquals(source, PlaybackSource.decode(source.encode()))
        assertEquals("paper lanterns", source.key)
        assertTrue(source.hasTarget)
    }

    @Test
    fun `an unfiltered library is the whole library`() {
        assertEquals(PlaybackSource.Library, PlaybackSource.libraryFiltered(" "))
        assertEquals(PlaybackSourceType.LIBRARY_FILTER, PlaybackSource.libraryFiltered("lant").type)
    }

    @Test
    fun `a search source without a query leads nowhere`() {
        assertFalse(PlaybackSource(PlaybackSourceType.SEARCH).hasTarget)
    }
}
