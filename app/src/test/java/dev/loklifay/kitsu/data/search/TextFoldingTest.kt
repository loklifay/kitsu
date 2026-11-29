package dev.loklifay.kitsu.data.search

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TextFoldingTest {

    @Test
    fun `case folding brackets every cased character`() {
        assertEquals("[кК][иИ][нН][оО]", "кино".toCaseFoldingGlob())
        assertEquals("[aA][cC]/[dD][cC]", "ac/dc".toCaseFoldingGlob())
    }

    @Test
    fun `case folding leaves caseless characters alone`() {
        assertEquals("2 4 6", "2 4 6".toCaseFoldingGlob())
        assertEquals("夜", "夜".toCaseFoldingGlob())
    }

    @Test
    fun `glob wildcards are escaped, not interpreted`() {
        assertEquals("[*][?][[]", "*?[".toCaseFoldingGlob())
    }

    @Test
    fun `search folding puts yo and ye in the same class`() {
        val klass = classFor('е', "елка".toSearchGlob())
        assertTrue('ё' in klass) { "е must match ё, got $klass" }
        assertTrue('Ё' in klass)
        assertTrue('Е' in klass)
    }

    @Test
    fun `search folding never merges short i into i`() {
        val klass = classFor('й', "мой".toSearchGlob())
        assertFalse('и' in klass) { "й is a letter of its own, got $klass" }
        assertTrue('Й' in klass)
    }

    @Test
    fun `search folding gathers accented latin onto its base letter`() {
        val klass = classFor('o', "motorhead".toSearchGlob())
        assertTrue('ö' in klass) { "o must match ö, got $klass" }
        assertTrue('ó' in klass)
        assertTrue('ø' in klass) { "the stroke forms have no NFD decomposition, got $klass" }
        assertTrue('O' in klass)
    }

    @Test
    fun `an accented query folds back onto the plain letter`() {
        val plain = classFor('o', "motorhead".toSearchGlob())
        val accented = classFor('ö', "motörhead".toSearchGlob())
        assertEquals(plain.toSet(), accented.toSet()) { "folding has to be symmetric" }
    }

    @Test
    fun `search folding keeps wildcards escaped`() {
        assertTrue("[*]" in "a*b".toSearchGlob())
    }

    private fun classFor(char: Char, glob: String): String {
        val classes = Regex("\\[([^]]*)]").findAll(glob).map { it.groupValues[1] }
        return classes.firstOrNull { char in it }
            ?: error("no class for '$char' in $glob")
    }
}
