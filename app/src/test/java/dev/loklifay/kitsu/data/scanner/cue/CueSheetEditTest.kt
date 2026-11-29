package dev.loklifay.kitsu.data.scanner.cue

import java.nio.charset.Charset
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CueSheetEditTest {

    @Test
    fun `a new track title rewrites that line and leaves every other one as it was`() {
        val edited = CueSheetEdit(tracks = mapOf(2 to CueTrackEdit(title = "Звезда по имени Солнце"))).applyTo(SHEET)

        val before = SHEET.split("\r\n")
        val after = edited.split("\r\n")
        assertEquals(before.size, after.size)
        val changed = before.indices.filter { before[it] != after[it] }
        assertEquals(listOf(before.indexOf("    TITLE \"Закрой за мной дверь, я ухожу\"")), changed)
        assertEquals("    TITLE \"Звезда по имени Солнце\"", after[changed.single()])
    }

    @Test
    fun `a track without a title gets one under its TRACK line, indented like its neighbours`() {
        val edited = CueSheetEdit(tracks = mapOf(3 to CueTrackEdit(title = "Война", performer = "Кино"))).applyTo(SHEET)

        val lines = edited.split("\r\n")
        val track = lines.indexOf("  TRACK 03 AUDIO")
        assertEquals(
            listOf("    TITLE \"Война\"", "    PERFORMER \"Кино\"", "    INDEX 01 09:23:30"),
            lines.subList(track + 1, track + 4),
        )
        assertEquals("Война", parseCueSheet(edited)?.files?.single()?.tracks?.last()?.title)
    }

    @Test
    fun `the album's fields go before the first FILE and read back as the sheet's`() {
        val edited = CueSheetEdit(title = "Группа крови", genre = "Post-Punk", date = "1988", discNumber = "1")
            .applyTo(SHEET)

        val sheet = requireNotNull(parseCueSheet(edited))
        assertEquals("Группа крови", sheet.title)
        assertEquals("Post-Punk", sheet.remarks["GENRE"])
        assertEquals("1988", sheet.remarks["DATE"])
        assertEquals("1", sheet.remarks["DISCNUMBER"])
        assertEquals("Кино", sheet.performer)
        val lines = edited.split("\r\n")
        assertEquals(lines.indexOf("TITLE \"Группа крови\"") + 1, lines.indexOfFirst { it.startsWith("FILE") })
    }

    @Test
    fun `a songwriter goes under its track and reads back as that track's`() {
        val edited = CueSheetEdit(tracks = mapOf(2 to CueTrackEdit(songwriter = "Виктор Цой"))).applyTo(SHEET)

        val tracks = requireNotNull(parseCueSheet(edited)).files.single().tracks
        assertEquals(listOf(null, "Виктор Цой", null), tracks.map { it.songwriter })
    }

    @Test
    fun `a blank value removes the line and a null one leaves it`() {
        val edited = CueSheetEdit(performer = "", genre = null, tracks = mapOf(1 to CueTrackEdit(performer = "")))
            .applyTo(SHEET)

        val sheet = requireNotNull(parseCueSheet(edited))
        assertNull(sheet.performer)
        assertEquals("Rock", sheet.remarks["GENRE"])
        assertNull(sheet.files.single().tracks.first().performer)
    }

    @Test
    fun `a remark that holds a space is quoted, and a quote inside a value becomes an apostrophe`() {
        val edited = CueSheetEdit(genre = "Hard Rock", title = "The \"Best\" Of").applyTo(SHEET)

        val lines = edited.split("\r\n")
        assertEquals(1, lines.count { it == "REM GENRE \"Hard Rock\"" })
        val sheet = requireNotNull(parseCueSheet(edited))
        assertEquals("Hard Rock", sheet.remarks["GENRE"])
        assertEquals("The 'Best' Of", sheet.title)
    }

    @Test
    fun `line endings and the final newline stay as the sheet had them`() {
        val unix = SHEET.replace("\r\n", "\n")

        val edited = CueSheetEdit(title = "Группа крови").applyTo(unix)

        assertEquals(false, '\r' in edited)
        assertEquals(true, edited.endsWith("INDEX 01 09:23:30\n"))
    }

    @Test
    fun `an edit goes back in the sheet's own charset while it can hold the text`() {
        val windows1251 = Charset.forName("windows-1251")
        val stored = SHEET.toByteArray(windows1251).readCueText()

        val bytes = stored.encode(CueSheetEdit(title = "Группа крови").applyTo(stored.text))

        assertEquals("Группа крови", parseCueSheet(String(bytes, windows1251))?.title)
    }

    @Test
    fun `text the sheet's charset cannot hold turns it into UTF-8 with a byte-order mark`() {
        val stored = SHEET.toByteArray(Charset.forName("windows-1251")).readCueText()

        val bytes = stored.encode(CueSheetEdit(title = "ひこうき雲").applyTo(stored.text))

        assertArrayEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), bytes.copyOf(3))
        assertEquals("ひこうき雲", parseCueSheet(bytes.decodeCueText())?.title)
        assertEquals("Кино", parseCueSheet(bytes.decodeCueText())?.performer)
    }

    private companion object {
        val SHEET = listOf(
            "REM GENRE Rock",
            "REM COMMENT \"ExactAudioCopy v1.6\"",
            "PERFORMER \"Кино\"",
            "FILE \"Кино - Группа крови.flac\" WAVE",
            "  TRACK 01 AUDIO",
            "    TITLE \"Группа крови\"",
            "    PERFORMER \"Кино\"",
            "    INDEX 01 00:00:00",
            "  TRACK 02 AUDIO",
            "    TITLE \"Закрой за мной дверь, я ухожу\"",
            "    INDEX 00 04:44:50",
            "    INDEX 01 04:46:00",
            "  TRACK 03 AUDIO",
            "    INDEX 01 09:23:30",
            "",
        ).joinToString("\r\n")
    }
}
