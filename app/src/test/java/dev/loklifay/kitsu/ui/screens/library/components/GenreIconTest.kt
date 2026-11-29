package dev.loklifay.kitsu.ui.screens.library.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A genre's icon is read from its name however the tagger spelled it. */
class GenreIconTest {

    @Test
    fun `the genres of a video site's categories get icons of their own`() {
        assertEquals(GenreIcon.ELECTRONIC, GenreIcon.of("Electro"))
        assertEquals(GenreIcon.ENTERTAINMENT, GenreIcon.of("Entertainment"))
        assertEquals(GenreIcon.SOUNDTRACK, GenreIcon.of("Film & Animation"))
        assertEquals(GenreIcon.GAMING, GenreIcon.of("Gaming"))
        assertEquals(GenreIcon.MUSIC, GenreIcon.of("Music"))
        assertEquals(GenreIcon.PEOPLE, GenreIcon.of("People & Blogs"))
    }

    @Test
    fun `case and separators do not matter`() {
        listOf("Hip-Hop", "hip hop", "HIPHOP", "Hip-Hop/Rap", "rap").forEach { name ->
            assertEquals(GenreIcon.HIP_HOP, GenreIcon.of(name), name)
        }
        listOf("R&B", "RnB", "Rhythm and Blues", "Soul").forEach { name ->
            assertEquals(GenreIcon.SOUL, GenreIcon.of(name), name)
        }
        listOf("Drum & Bass", "drum'n'bass", "Drum and Bass", "Techno").forEach { name ->
            assertEquals(GenreIcon.ELECTRONIC, GenreIcon.of(name), name)
        }
        assertEquals(GenreIcon.LOFI, GenreIcon.of("Lo-Fi"))
    }

    @Test
    fun `the narrower genre wins over the broad one`() {
        assertEquals(GenreIcon.ROCK, GenreIcon.of("Classic Rock"))
        assertEquals(GenreIcon.METAL, GenreIcon.of("Heavy Metal"))
        assertEquals(GenreIcon.LOFI, GenreIcon.of("Lo-fi Hip Hop"))
        assertEquals(GenreIcon.GAMING, GenreIcon.of("Video Game Soundtrack"))
        assertEquals(GenreIcon.CLASSICAL, GenreIcon.of("Classical"))
    }

    @Test
    fun `a word inside another word is no match`() {
        assertEquals(GenreIcon.ELECTRONIC, GenreIcon.of("Dubstep"))
        assertEquals(GenreIcon.DEFAULT, GenreIcon.of("Popcorn"))
    }

    @Test
    fun `cyrillic names fold their case too`() {
        assertEquals(GenreIcon.ROCK, GenreIcon.of("РОК"))
        assertEquals(GenreIcon.CHANSON, GenreIcon.of("Шансон"))
    }

    @Test
    fun `an unknown or blank genre keeps the default glyph`() {
        assertEquals(GenreIcon.DEFAULT, GenreIcon.of(""))
        assertEquals(GenreIcon.DEFAULT, GenreIcon.of("Vaporwave & Co"))
    }
}
