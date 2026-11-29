package dev.loklifay.kitsu.data.scanner

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * MediaStore gives a file's date in whole seconds, Kitsu's own rewrites and the folder walk in
 * milliseconds; the same version of a file must read as unchanged whichever of them dated it.
 */
class FileDatesTest {

    @Test
    fun `MediaStore's second of a file Kitsu rewrote is the same version, and the row keeps its milliseconds`() {
        val written = SECOND + 734L

        assertFalse(isNewerFileDate(scanned = SECOND, stored = written))
        assertEquals(written, rereadFileDate(scanned = SECOND, stored = written))
    }

    @Test
    fun `a later second in MediaStore is a new version`() {
        assertTrue(isNewerFileDate(scanned = SECOND + 1_000L, stored = SECOND + 734L))
        assertEquals(SECOND + 1_000L, rereadFileDate(scanned = SECOND + 1_000L, stored = SECOND + 734L))
    }

    @Test
    fun `the walk's milliseconds against a row MediaStore dated compare by the second`() {
        assertFalse(isNewerFileDate(scanned = SECOND + 250L, stored = SECOND))
        assertEquals(SECOND, rereadFileDate(scanned = SECOND + 250L, stored = SECOND))
        assertTrue(isNewerFileDate(scanned = SECOND + 1_250L, stored = SECOND))
    }

    @Test
    fun `two dates in milliseconds compare exactly`() {
        assertTrue(isNewerFileDate(scanned = SECOND + 800L, stored = SECOND + 200L))
        assertEquals(SECOND + 800L, rereadFileDate(scanned = SECOND + 800L, stored = SECOND + 200L))
        assertFalse(isNewerFileDate(scanned = SECOND + 200L, stored = SECOND + 200L))
    }

    @Test
    fun `a file put back to an older version takes the older date`() {
        assertEquals(SECOND - 60_000L, rereadFileDate(scanned = SECOND - 60_000L, stored = SECOND + 734L))
    }

    private companion object {
        const val SECOND = 1_700_000_000_000L
    }
}
