package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Who a credit counts for. Only the joins that are never part of a name split it: a band called
 * "Simon & Garfunkel" or "Earth, Wind & Fire" must stay one artist.
 */
class ArtistCreditTest {

    @Test
    fun `featuring in any spelling names both`() {
        listOf("A feat. B", "A feat B", "A ft. B", "A FT B", "A featuring B").forEach {
            assertEquals(listOf("A", "B"), creditedArtists(it), it)
        }
    }

    @Test
    fun `a feature in brackets is read the same way`() {
        assertEquals(listOf("A", "B"), creditedArtists("A (feat. B)"))
        assertEquals(listOf("A", "B"), creditedArtists("A [ft. B]"))
    }

    @Test
    fun `semicolons and spaced slashes list artists`() {
        assertEquals(listOf("A", "B", "C"), creditedArtists("A; B;C"))
        assertEquals(listOf("A", "B"), creditedArtists("A / B"))
    }

    @Test
    fun `ampersands, commas and bare slashes stay part of the name`() {
        listOf("Simon & Garfunkel", "Earth, Wind & Fire", "AC/DC", "Tyler, The Creator").forEach {
            assertEquals(listOf(it), creditedArtists(it), it)
        }
    }

    @Test
    fun `a word merely containing ft or feat is not a join`() {
        assertEquals(listOf("Daft Punk"), creditedArtists("Daft Punk"))
        assertEquals(listOf("Little Feat"), creditedArtists("Little Feat"))
    }

    @Test
    fun `a credit with nothing to split comes back exactly as tagged`() {
        assertEquals(listOf(" Kavinsky "), creditedArtists(" Kavinsky "))
        assertEquals(listOf(""), creditedArtists(""))
    }

    @Test
    fun `the same artist named twice counts once`() {
        assertEquals(listOf("A", "B"), creditedArtists("A feat. B; A"))
    }
}
