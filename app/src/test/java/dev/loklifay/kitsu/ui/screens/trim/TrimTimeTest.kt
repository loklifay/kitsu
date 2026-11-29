package dev.loklifay.kitsu.ui.screens.trim

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A start or an end typed straight into the editor's readout. */
class TrimTimeTest {

    @Test
    fun `the forms people type all read`() {
        assertEquals(62_500L, parseTrimTime("1:02.5"))
        assertEquals(62_500L, parseTrimTime("1:02,5"))
        assertEquals(62_500L, parseTrimTime("62.5"))
        assertEquals(62_000L, parseTrimTime(" 62 "))
        assertEquals(3_723_000L, parseTrimTime("1:02:03"))
    }

    @Test
    fun `anything else is refused rather than guessed`() {
        listOf("", "1::2", "abc", "-5", "1:-2", "1:2:3:4", "1:").forEach { assertNull(parseTrimTime(it), it) }
    }

    @Test
    fun `what the readout shows reads back to the same moment`() {
        assertEquals(62_500L, parseTrimTime(62_500L.trimTime()))
    }
}
