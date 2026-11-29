package dev.loklifay.kitsu.domain.repository

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** "Bach" in search or "play Bach" in the car: the name is matched against every way the library names a composer. */
class ComposerNamedTest {

    private val johannSebastian = ComposerWithCount(
        name = "J. S. Bach",
        sortName = "Bach, Johann Sebastian",
        trackCount = 40,
        spellings = listOf("Bach", "J. S. Bach"),
    )
    private val carlPhilipp = ComposerWithCount("C. P. E. Bach", "Bach, Carl Philipp Emanuel", trackCount = 3)
    private val gounod = ComposerWithCount("Charles Gounod", sortName = null, trackCount = 5)
    private val composers = listOf(carlPhilipp, johannSebastian, gounod)

    @Test
    fun `a spelling, the sort name or its family name finds the composer, folding case`() {
        assertEquals(johannSebastian, composers.composerNamed("j. s. bach"))
        assertEquals(carlPhilipp, composers.composerNamed("Bach, Carl Philipp Emanuel"))
        assertEquals(gounod, composers.composerNamed(" CHARLES GOUNOD "))
    }

    @Test
    fun `a family name two composers share goes to the one with more tracks`() {
        assertEquals(johannSebastian, composers.composerNamed("bach"))
    }

    @Test
    fun `anything else is left to the text search`() {
        assertNull(composers.composerNamed("Gounod"))
        assertNull(composers.composerNamed("Toccata"))
        assertNull(composers.composerNamed("  "))
    }
}
