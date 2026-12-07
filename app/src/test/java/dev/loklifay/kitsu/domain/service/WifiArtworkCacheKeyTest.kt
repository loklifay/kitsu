package dev.loklifay.kitsu.domain.service

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The web list asks for a cover per row, and an album's rows share one cover file: one render must serve
 * them all. A picture embedded in the audio is keyed by the file, so rewriting it must not serve the old one.
 */
class WifiArtworkCacheKeyTest {

    @Test
    fun `tracks pointing at one cover file share its render at a size`() {
        val cover = "file:///data/covers/5d41402abc4b2a76b9719d911017c592.jpg"

        assertEquals(WifiArtwork.uriKey(cover, 128), WifiArtwork.uriKey(cover, 128))
        assertNotEquals(WifiArtwork.uriKey(cover, 128), WifiArtwork.uriKey(cover, 256))
    }

    @Test
    fun `rewriting a file with its picture inside gives it a new key`(@TempDir dir: File) {
        val audio = File(dir, "track.flac").apply { writeText("audio with a picture") }
        val before = WifiArtwork.embeddedKey(audio, 128)

        audio.writeText("audio with another picture")

        assertNotEquals(before, WifiArtwork.embeddedKey(audio, 128))
    }
}
