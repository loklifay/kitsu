package dev.loklifay.kitsu.data.scanner.cue

import java.nio.charset.Charset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CueSheetTest {

    @Test
    fun `an EAC sheet yields the album, the tracks and their starts`() {
        val sheet = requireNotNull(parseCueSheet(EAC_SHEET))

        assertEquals("Группа крови", sheet.title)
        assertEquals("Кино", sheet.performer)
        assertEquals("1988", sheet.remarks["DATE"])
        assertEquals("Rock", sheet.remarks["GENRE"])
        val file = sheet.files.single()
        assertEquals("Кино - Группа крови.flac", file.name)
        assertEquals(listOf(1, 2, 3), file.tracks.map { it.number })
        assertEquals(listOf("Группа крови", "Закрой за мной дверь, я ухожу", "Война"), file.tracks.map { it.title })
        assertEquals(listOf(0L, 286_000_000L, 563_400_000L), file.tracks.map { it.startUs })
        assertEquals("-6.20 dB", file.tracks[0].remarks["REPLAYGAIN_TRACK_GAIN"])
        assertEquals("-7.10 dB", sheet.remarks["REPLAYGAIN_ALBUM_GAIN"])
    }

    @Test
    fun `a sheet that numbers a track below one is broken`() {
        for (number in listOf("00", "-1")) {
            val text = EAC_SHEET.replace("TRACK 01", "TRACK $number")

            assertNull(parseCueSheet(text))
            assertEquals(true, parseCueSheetAsWritten(text)?.isBroken)
        }
    }

    @Test
    fun `a track takes INDEX 01, so its pregap plays at the end of the track before it`() {
        val track = requireNotNull(parseCueSheet(EAC_SHEET)).files.single().tracks[1]

        assertEquals(286_000_000L, track.startUs)
    }

    /** A CD frame is 13⅓ ms: a start kept in milliseconds would miss its sample by up to 15 at 44.1 kHz. */
    @Test
    fun `a start between milliseconds still names its sample`() {
        val startUs = requireNotNull(parseCueTime("00:02:01"))

        assertEquals(2_013_333L, startUs)
        assertEquals(2L * 44_100 + 588, (startUs * 44_100 + 500_000) / 1_000_000)
    }

    @Test
    fun `a per-track performer stays with its track, the sheet's with the album`() {
        val sheet = requireNotNull(
            parseCueSheet(
                """
                PERFORMER "Various"
                FILE "mix.flac" WAVE
                  TRACK 01 AUDIO
                    PERFORMER "Aria"
                    INDEX 01 00:00:00
                  TRACK 02 AUDIO
                    INDEX 01 03:00:00
                """.trimIndent(),
            ),
        )

        assertEquals("Various", sheet.performer)
        assertEquals(listOf("Aria", null), sheet.files.single().tracks.map { it.performer })
    }

    @Test
    fun `a songwriter stays with its track, the sheet's with the album`() {
        val sheet = requireNotNull(
            parseCueSheet(
                """
                SONGWRITER "Виктор Цой"
                FILE "album.flac" WAVE
                  TRACK 01 AUDIO
                    SONGWRITER "Юрий Каспарян"
                    INDEX 01 00:00:00
                  TRACK 02 AUDIO
                    INDEX 01 03:00:00
                """.trimIndent(),
            ),
        )

        assertEquals("Виктор Цой", sheet.songwriter)
        assertEquals(listOf("Юрий Каспарян", null), sheet.files.single().tracks.map { it.songwriter })
    }

    @Test
    fun `a data track and a track without an index are dropped`() {
        val sheet = requireNotNull(
            parseCueSheet(
                """
                FILE "image.wav" WAVE
                  TRACK 01 AUDIO
                    INDEX 01 00:00:00
                  TRACK 02 MODE1/2352
                    INDEX 01 04:00:00
                  TRACK 03 AUDIO
                    TITLE "No index"
                """.trimIndent(),
            ),
        )

        assertEquals(listOf(1), sheet.files.single().tracks.map { it.number })
    }

    @Test
    fun `a track with only INDEX 00 starts there`() {
        val sheet = requireNotNull(parseCueSheet("FILE a.wav WAVE\nTRACK 01 AUDIO\nINDEX 00 00:02:00\n"))

        assertEquals(2_000_000L, sheet.files.single().tracks.single().startUs)
        assertEquals("a.wav", sheet.files.single().name)
    }

    @Test
    fun `a sheet over two files keeps each file's own tracks`() {
        val sheet = requireNotNull(
            parseCueSheet(
                """
                FILE "disc1.flac" WAVE
                  TRACK 01 AUDIO
                    INDEX 01 00:00:00
                FILE "disc2.flac" WAVE
                  TRACK 02 AUDIO
                    INDEX 01 00:00:00
                """.trimIndent(),
            ),
        )

        assertEquals(listOf("disc1.flac", "disc2.flac"), sheet.files.map { it.name })
        assertEquals(listOf(listOf(1), listOf(2)), sheet.files.map { file -> file.tracks.map { it.number } })
    }

    @Test
    fun `keywords are matched in any case and lines may end in CRLF`() {
        val text = "file \"a.flac\" wave\r\n  track 01 audio\r\n    title \"A\"\r\n    index 01 00:00:00\r\n"

        val sheet = requireNotNull(parseCueSheet(text))

        assertEquals("A", sheet.files.single().tracks.single().title)
    }

    @Test
    fun `text that holds no audio track is not a sheet`() {
        assertNull(parseCueSheet("REM just a comment\nTITLE \"Nothing\"\n"))
        assertNull(parseCueSheet(""))
    }

    @Test
    fun `cue time counts 75 frames to the second and lets minutes run past an hour`() {
        assertEquals(0L, parseCueTime("00:00:00"))
        assertEquals(1_000_000L, parseCueTime("00:01:00"))
        assertEquals(986_667L, parseCueTime("00:00:74"))
        assertEquals(4_413_400_000L, parseCueTime("73:33:30"))
        assertNull(parseCueTime("00:60:00"))
        assertNull(parseCueTime("00:00:75"))
        assertNull(parseCueTime("1:2"))
    }

    @Test
    fun `a windows-1251 sheet is read as Cyrillic`() {
        val text = requireNotNull(EAC_SHEET.toByteArray(Charset.forName("windows-1251")).decodeCueText())

        assertEquals("Группа крови", parseCueSheet(text)?.title)
    }

    @Test
    fun `a Shift_JIS sheet is read as Japanese`() {
        val source = "TITLE \"ひこうき雲\"\nPERFORMER \"荒井由実\"\n" +
            "FILE \"album.flac\" WAVE\n  TRACK 01 AUDIO\n    INDEX 01 00:00:00\n"

        val text = source.toByteArray(Charset.forName("Shift_JIS")).decodeCueText()

        assertEquals("ひこうき雲", parseCueSheet(text)?.title)
    }

    @Test
    fun `a byte-order mark decides the charset`() {
        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + EAC_SHEET.toByteArray(Charsets.UTF_8)
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + EAC_SHEET.toByteArray(Charsets.UTF_16LE)

        assertEquals("Кино", parseCueSheet(withBom.decodeCueText())?.performer)
        assertEquals("Кино", parseCueSheet(utf16.decodeCueText())?.performer)
        assertEquals("Кино", parseCueSheet(EAC_SHEET.toByteArray(Charsets.UTF_8).decodeCueText())?.performer)
    }

    private companion object {
        val EAC_SHEET = """
            REM GENRE Rock
            REM DATE 1988
            REM DISCID 9A0B6C0D
            REM COMMENT "ExactAudioCopy v1.6"
            REM REPLAYGAIN_ALBUM_GAIN -7.10 dB
            REM REPLAYGAIN_ALBUM_PEAK 0.988525
            PERFORMER "Кино"
            TITLE "Группа крови"
            FILE "Кино - Группа крови.flac" WAVE
              TRACK 01 AUDIO
                TITLE "Группа крови"
                PERFORMER "Кино"
                REM REPLAYGAIN_TRACK_GAIN -6.20 dB
                REM REPLAYGAIN_TRACK_PEAK 0.988525
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Закрой за мной дверь, я ухожу"
                PERFORMER "Кино"
                INDEX 00 04:44:50
                INDEX 01 04:46:00
              TRACK 03 AUDIO
                TITLE "Война"
                PERFORMER "Кино"
                INDEX 01 09:23:30
        """.trimIndent()
    }
}
