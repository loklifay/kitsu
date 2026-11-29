package dev.loklifay.kitsu.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The MIME subtype alone would name every MP3 "MPEG", so the extension and a translation table come first. */
class AudioFormatNameTest {

    @Test
    fun `a known extension names the format`() {
        assertEquals("MP3", audioFormatName("song.mp3", "audio/mpeg"))
        assertEquals("M4A", audioFormatName("song.M4A", "audio/mp4"))
        assertEquals("FLAC", audioFormatName("song.flac", null))
    }

    @Test
    fun `without a known extension the MIME type is translated, not echoed`() {
        assertEquals("MP3", audioFormatName("track", "audio/mpeg"))
        assertEquals("M4A", audioFormatName("track.bin", "audio/mp4"))
        assertEquals("WAV", audioFormatName("track", "audio/x-wav"))
        assertEquals("MATROSKA", audioFormatName("track", "audio/x-matroska"))
    }

    @Test
    fun `nothing to go by gives nothing`() {
        assertNull(audioFormatName("track", null))
        assertEquals("XYZ", audioFormatName("track.xyz", "audio/"))
    }
}
