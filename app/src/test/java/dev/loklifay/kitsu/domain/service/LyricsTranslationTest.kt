package dev.loklifay.kitsu.domain.service

import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A translated LRC repeats a timestamp; the translation must survive an exported `.lrc` and the editor's "=" lines. */
class LyricsTranslationTest {

    private val parser = LyricsParserService()

    @Test
    fun `a line sharing the timestamp of the one before translates it`() {
        val lines = parser.parseLrc("[00:10.00]Hello\n[00:10.00]Привет\n[00:12.00]World")

        assertEquals(listOf("Hello", "World"), lines.map { it.text })
        assertEquals("Привет", lines.first().translation)
        assertNull(lines.last().translation)
    }

    @Test
    fun `the file's order decides which line is the song`() {
        val lines = parser.parseLrc("[00:12.00]World\n[00:10.00]Hello\n[00:10.00]Привет")

        assertEquals("Hello", lines.first().text)
        assertEquals("Привет", lines.first().translation)
    }

    @Test
    fun `further lines at the same time join the translation`() {
        val lines = parser.parseLrc("[00:10.00]こんにちは\n[00:10.00]konnichiwa\n[00:10.00]Привет")

        assertEquals("konnichiwa\nПривет", lines.single().translation)
    }

    @Test
    fun `credits piled at zero stay separate lines`() {
        val lines = parser.parseLrc("[00:00.00]作词 : A\n[00:00.00]作曲 : B\n[00:10.00]Hello")

        assertEquals(listOf("作词 : A", "作曲 : B", "Hello"), lines.map { it.text })
    }

    @Test
    fun `an exported lrc reads back with its translations`() {
        val lines = parser.parseLrc("[00:10.00]Hello\n[00:10.00]Привет\n[00:12.50]World")

        assertEquals(lines, parser.parseLrc(parser.generateLrc(lines)))
    }

    @Test
    fun `word timing is written back as enhanced lrc`() {
        val lines = parser.parseLrc("[00:10.00]<00:10.00>Раз <00:10.50>два\n[00:10.00]One two")

        assertEquals(lines, parser.parseLrc(parser.generateLrc(lines)))
    }

    @Test
    fun `the original alone can be written`() {
        val lines = parser.parseLrc("[00:10.00]Hello\n[00:10.00]Привет")

        assertEquals("[00:10.00] Hello\n", parser.generateLrc(lines, songOnly = true))
    }

    @Test
    fun `timestamps are written in ascii digits whatever the locale`() {
        val default = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("[01:02.30] Hello\n", parser.generateLrc(listOf(LyricsLine(62_300, "Hello"))))
        } finally {
            Locale.setDefault(default)
        }
    }

    @Test
    fun `the editor shows a translation as a marked line and reads it back`() {
        val lines = parser.parseLrc("[00:10.00]Hello\n[00:10.00]Привет\n[00:12.00]World")
        val text = parser.editableText(lines)

        assertEquals("Hello\n= Привет\nWorld", text)
        assertEquals(
            listOf("Hello" to "Привет", "World" to null),
            parser.parseEditedText(text).map { it.text to it.translation },
        )
    }

    @Test
    fun `a marked line with nothing above it is an ordinary line`() {
        val lines = parser.parseEditedText("= Привет\nHello\n=\n")

        assertEquals(listOf("= Привет", "Hello", "="), lines.map { it.text })
        assertNull(lines[1].translation)
    }
}
