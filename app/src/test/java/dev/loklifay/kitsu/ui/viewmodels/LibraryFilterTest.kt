package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The floating search row narrows the open tab, and it does so in Kotlin: `LIKE` and
 * `COLLATE NOCASE` fold ASCII only, so the same query in SQL would silently never match Cyrillic.
 */
class LibraryFilterTest {

    @Test
    fun `a fragment inside a word matches, in either case`() {
        val track = track(title = "Master of Puppets", artist = "Metallica")

        assertTrue(track.matchesFilter("PUPPET"))
        assertTrue(track.matchesFilter("tallic"))
        assertFalse(track.matchesFilter("Ride the Lightning"))
    }

    @Test
    fun `Cyrillic folds too — the reason this is not a LIKE`() {
        val track = track(title = "Группа крови", artist = "Кино")

        assertTrue(track.matchesFilter("кино"))
        assertTrue(track.matchesFilter("КРОВИ"))
    }

    @Test
    fun `the album counts, and a track without one does not throw`() {
        assertTrue(track(album = "Reign in Blood").matchesFilter("reign"))
        assertFalse(track(album = null).matchesFilter("reign"))
    }

    @Test
    fun `an album matches by its own name or by its artist`() {
        val album = Album(name = "Ride the Lightning", artist = "Metallica")

        assertTrue(album.matchesFilter("lightning"))
        assertTrue(album.matchesFilter("metal"))
        assertFalse(album.matchesFilter("puppets"))
    }

    @Test
    fun `a genre matches by name`() {
        val genre = GenreWithCount(genre = "Progressive Rock", trackCount = 12)

        assertTrue(genre.matchesFilter("rock"))
        assertFalse(genre.matchesFilter("jazz"))
    }

    private fun track(title: String = "Track", artist: String = "Artist", album: String? = "Album") = Track(
        id = 1,
        title = title,
        artist = artist,
        album = album,
        duration = 200_000L,
        filePath = "/music/track.mp3",
        fileName = "track.mp3",
        fileSize = 1024L,
    )
}
