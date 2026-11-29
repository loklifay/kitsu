package dev.loklifay.kitsu.data.search

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class KeyboardLayoutTest {

    @Test
    fun `latin typed on a russian layout becomes russian`() {
        assertEquals("кино", "rbyj".swapKeyboardLayout())
        assertEquals("земфира", "ptvabhf".swapKeyboardLayout())
        assertEquals("привет", "ghbdtn".swapKeyboardLayout())
    }

    @Test
    fun `russian typed on an english layout becomes latin`() {
        assertEquals("rbyj", "кино".swapKeyboardLayout())
        assertEquals("metallica", "ьуефддшсф".swapKeyboardLayout())
    }

    @Test
    fun `the mapping is a bijection`() {
        val roundTrip = "кино".swapKeyboardLayout()?.swapKeyboardLayout()
        assertEquals("кино", roundTrip)
    }

    @Test
    fun `punctuation on the keyboard is mapped too`() {
        assertEquals("ёж", "`;".swapKeyboardLayout())
    }

    @Test
    fun `text with nothing to swap returns null`() {
        assertNull("2024".swapKeyboardLayout())
        assertNull("".swapKeyboardLayout())
        assertNull("夜".swapKeyboardLayout())
    }

    @Test
    fun `digits and spaces survive the swap`() {
        assertEquals("кино 90", "rbyj 90".swapKeyboardLayout())
    }
}
