package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The transliterator is a table here; under test is the choice of runs, above all that kanji stay (ICU: Mandarin). */
class LyricsRomanizerTest {

    private val romanizer = LyricsRomanizer {
        Transliteration { text -> text.map { LATIN[it] ?: it.toString() }.joinToString("") }
    }

    @Test
    fun `a line already in latin letters gets nothing`() {
        val lines = romanizer.romanize(listOf(LyricsLine(0, "Hello, world")))

        assertNull(lines.single().romanization)
        assertFalse(romanizer.canRomanize(listOf(LyricsLine(0, "Hello, world"))))
    }

    @Test
    fun `cyrillic is transliterated`() {
        assertEquals("privet", romanizer.romanize(listOf(LyricsLine(0, "привет"))).single().romanization)
    }

    @Test
    fun `kanji stay as written once the text holds kana`() {
        val lines = romanizer.romanize(listOf(LyricsLine(0, "中わたし"), LyricsLine(0, "中文")))

        assertEquals("中watashi", lines[0].romanization)
        // A line of kanji alone has nothing to show under it in a Japanese text.
        assertNull(lines[1].romanization)
    }

    @Test
    fun `han without kana is read as chinese`() {
        assertEquals("zhongwen", romanizer.romanize(listOf(LyricsLine(0, "中文"))).single().romanization)
    }

    @Test
    fun `nothing is offered where the platform has no transliterator`() {
        val unavailable = LyricsRomanizer(null)
        val lines = listOf(LyricsLine(0, "привет"))

        assertFalse(unavailable.canRomanize(lines))
        assertEquals(lines, unavailable.romanize(lines))
        assertTrue(romanizer.canRomanize(lines))
    }

    private companion object {
        val LATIN = mapOf(
            'п' to "p", 'р' to "r", 'и' to "i", 'в' to "v", 'е' to "e", 'т' to "t",
            'わ' to "wa", 'た' to "ta", 'し' to "shi",
            '中' to "zhong", '文' to "wen",
        )
    }
}
