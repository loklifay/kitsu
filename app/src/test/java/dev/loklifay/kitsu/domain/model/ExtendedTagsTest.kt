package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Numbers arrive the way taggers write them ("3/5", a BPM of "120.50" in a Vorbis comment, a movement
 * as "IV"), and a classical track list names a movement by its Roman number.
 */
class ExtendedTagsTest {

    @Test
    fun `a tag number reads plain, with a total, as a decimal or as a Roman numeral`() {
        assertEquals(3, parseTagNumber("3"))
        assertEquals(3, parseTagNumber(" 3/5 "))
        assertEquals(121, parseTagNumber("120.50"))
        assertEquals(4, parseTagNumber("IV"))
        assertEquals(14, parseTagNumber("xiv"))
    }

    @Test
    fun `zero, words and a Roman numeral spelled wrong are no number`() {
        assertNull(parseTagNumber("0"))
        assertNull(parseTagNumber("fast"))
        assertNull(parseTagNumber("IIII"))
        assertNull(parseTagNumber(""))
    }

    @Test
    fun `a movement is labelled by its Roman number, or by its name alone`() {
        assertEquals("II. Andante", ExtendedTags(movement = "Andante", movementNumber = 2).movementLabel)
        assertEquals("Andante", ExtendedTags(movement = "Andante").movementLabel)
        assertNull(ExtendedTags(movementNumber = 2).movementLabel)
    }

    @Test
    fun `a composer tag names several composers by semicolon or spaced slash, not by a bare slash`() {
        assertEquals(listOf("Bach", "Gounod"), composersOf("Bach; Gounod"))
        assertEquals(listOf("Lennon", "McCartney"), composersOf("Lennon / McCartney"))
        assertEquals(listOf("AC/DC"), composersOf("AC/DC"))
        assertEquals(emptyList<String>(), composersOf(" ; "))
    }

    @Test
    fun `a line names the work and the movement only when asked to and when both are tagged`() {
        val track = Track(
            title = "Symphony No. 5: II",
            artist = "Wiener Philharmoniker",
            duration = 0,
            filePath = "",
            fileName = "",
            fileSize = 0,
            extended = ExtendedTags(work = "Symphony No. 5", movement = "Andante con moto", movementNumber = 2),
        )

        assertEquals("Symphony No. 5 — II. Andante con moto", track.lineTitle(classical = true))
        assertEquals("Symphony No. 5: II", track.lineTitle(classical = false))
        assertEquals("Symphony No. 5: II", track.copy(extended = ExtendedTags(work = "Symphony No. 5")).lineTitle(true))
    }

    @Test
    fun `blank values and unreadable numbers are left out, as a missing tag is`() {
        val tags = ExtendedTags.of(
            mapOf(ExtendedTag.COMPOSER to "  ", ExtendedTag.BPM to "fast", ExtendedTag.WORK to " Mass "),
        )

        assertEquals(ExtendedTags(work = "Mass"), tags)
    }
}
