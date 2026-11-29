package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Deezer returns the closest artist, tribute acts included; a wrong face beats none, so names match both ways. */
class RemoteArtistMatchTest {

    @Test
    fun `accepts the same name`() {
        assertTrue(ArtistCandidate("https://example/photo", "Metallica").matches("Metallica"))
    }

    @Test
    fun `rejects a tribute act whose name merely contains the artist`() {
        assertFalse(ArtistCandidate("https://example/photo", "Metallica Tribute Band").matches("Metallica"))
    }

    @Test
    fun `rejects a different artist entirely`() {
        assertFalse(ArtistCandidate("https://example/photo", "Megadeth").matches("Metallica"))
    }

    @Test
    fun `matches across case and punctuation`() {
        assertTrue(ArtistCandidate("https://example/photo", "AC/DC").matches("ac dc"))
    }

    @Test
    fun `matches a Cyrillic name regardless of case`() {
        assertTrue(ArtistCandidate("https://example/photo", "КИНО").matches("Кино"))
    }

    @Test
    fun `rejects a candidate the source did not name`() {
        assertFalse(ArtistCandidate("https://example/photo", null).matches("Metallica"))
    }
}
