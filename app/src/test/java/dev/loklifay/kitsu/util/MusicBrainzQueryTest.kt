package dev.loklifay.kitsu.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Tag text cannot go verbatim into the Lucene query: a quote would close the phrase early and a blank
 * title would leave a leading "AND".
 */
class MusicBrainzQueryTest {

    @Test
    fun `the fields that have something to say are joined with AND`() {
        assertEquals(
            "recording:\"Enter Sandman\" AND artist:\"Metallica\"",
            musicBrainzQuery("recording" to "Enter Sandman", "artist" to "Metallica"),
        )
    }

    @Test
    fun `a field with nothing to say leaves no dangling AND`() {
        assertEquals(
            "artist:\"Metallica\"",
            musicBrainzQuery("recording" to "   ", "artist" to "Metallica"),
        )
        assertEquals(
            "release:\"Ride the Lightning\"",
            musicBrainzQuery("release" to "Ride the Lightning", "artist" to null),
        )
    }

    @Test
    fun `a query nothing was asked about is empty rather than malformed`() {
        assertEquals("", musicBrainzQuery("recording" to null, "artist" to ""))
    }

    @Test
    fun `a quote inside a value cannot close the phrase early`() {
        assertEquals(
            "artist:\"Weird  Al  Yankovic\"",
            musicBrainzQuery("artist" to "Weird \"Al\" Yankovic"),
        )
    }
}
