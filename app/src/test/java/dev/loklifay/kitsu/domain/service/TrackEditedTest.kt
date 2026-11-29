package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.TrackEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A year is a number, so only an explicit clear empties it; a plain edit of other fields keeps it. */
class TrackEditedTest {

    private val row = TrackEntity(
        title = "Track",
        artist = "Artist",
        year = 1999,
        duration = 200_000L,
        filePath = "/music/track.flac",
        fileName = "track.flac",
        fileSize = 1L,
        dateModified = 1L,
    )

    @Test
    fun `a cleared year leaves the row without one`() {
        assertNull(row.edited(TrackMetadataUpdate(clearYear = true), dateModified = null, artworkUri = null).year)
    }

    @Test
    fun `an edit that does not touch the year keeps it`() {
        assertEquals(1999, row.edited(TrackMetadataUpdate(genre = "Jazz"), dateModified = null, artworkUri = null).year)
    }
}
