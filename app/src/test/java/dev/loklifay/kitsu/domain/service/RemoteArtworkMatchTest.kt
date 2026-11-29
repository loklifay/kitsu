package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Cover searches answer fuzzily (iTunes gives "Ride the Lightning" for "Master of Puppets"), so hits are checked. */
class RemoteArtworkMatchTest {

    @Test
    fun `rejects a different album by the same artist`() {
        val candidate = Candidate("https://example/cover", "Ride the Lightning", "Metallica")
        assertFalse(candidate.matches("Master of Puppets", "Metallica"))
    }

    @Test
    fun `accepts the same album with a reissue suffix`() {
        val candidate = Candidate("https://example/cover", "Master of Puppets (Remastered)", "Metallica")
        assertTrue(candidate.matches("Master of Puppets", "Metallica"))
    }

    @Test
    fun `rejects the same album title by a different artist`() {
        val candidate = Candidate("https://example/cover", "Master of Puppets", "Tribute Band")
        assertFalse(candidate.matches("Master of Puppets", "Metallica"))
    }

    @Test
    fun `accepts a candidate whose artist the source did not report`() {
        val candidate = Candidate("https://example/cover", "Кино. Группа крови", null)
        assertTrue(candidate.matches("Группа крови", "Кино"))
    }

    @Test
    fun `matches across case and punctuation`() {
        val candidate = Candidate("https://example/cover", "ГРУППА КРОВИ!", "кино")
        assertTrue(candidate.matches("Группа крови", "Кино"))
    }

    @Test
    fun `rejects an empty album title`() {
        assertFalse(Candidate("https://example/cover", "", "Metallica").matches("Master of Puppets", "Metallica"))
    }
}
