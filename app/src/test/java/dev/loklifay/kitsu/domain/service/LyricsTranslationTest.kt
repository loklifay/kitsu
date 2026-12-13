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
    fun `word timing keeps the whole text of its line`() {
        val texts = mapOf(
            "Раз <00:10.50>два" to "Раз два",
            "Раз два<00:12.00>" to "Раз два",
            "<00:10.00>君<00:10.50>の<00:11.00>名" to "君の名",
            "<00:10.00>Hel<00:10.20>lo" to "Hello",
            "<00:10.00>I <3 you" to "I <3 you",
            "да <00:10.50>да" to "да да",
            "<00:10.00>Раз<00:10.50> два" to "Раз два",
        )

        for ((tagged, text) in texts) {
            val lines = parser.parseLrc("[00:10.00]$tagged")

            assertEquals(text, lines.single().text)
            assertEquals("[00:10.00] $tagged\n", parser.generateLrc(lines))
            assertEquals(lines, parser.parseLrc(parser.generateLrc(lines)))
            assertEquals(text, lines.single().sungSpans().joinToString("") { it.text })
        }
    }

    @Test
    fun `spaces on both sides of a word tag are one gap`() {
        val lines = parser.parseLrc("[00:10.00] <00:10.00> Раз <00:10.50> два <00:11.00>")

        assertEquals("Раз два", lines.single().text)
        assertEquals("[00:10.00] <00:10.00>Раз <00:10.50>два<00:11.00>\n", parser.generateLrc(lines))
        assertEquals(lines, parser.parseLrc(parser.generateLrc(lines)))
    }

    @Test
    fun `a repeated line and a translation keep the text before the first word tag`() {
        val lines = parser.parseLrc("[00:10.00][00:30.00]Раз <00:10.50>два\n[00:10.00]One two")

        assertEquals(listOf("Раз два" to "One two", "Раз два" to null), lines.map { it.text to it.translation })
        assertEquals(lines, parser.parseLrc(parser.generateLrc(lines)))
    }

    @Test
    fun `text before the first word tag is sung from the start of the line`() {
        val line = parser.parseLrc("[00:10.00]Раз <00:10.50>два <00:11.00>три").single()

        assertEquals(
            listOf(SungSpan(10_000, "Раз "), SungSpan(10_500, "два "), SungSpan(11_000, "три")),
            line.sungSpans(),
        )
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
