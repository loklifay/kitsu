package dev.loklifay.kitsu.data.scanner.cue

import dev.loklifay.kitsu.data.scanner.ScannedTrackData
import dev.loklifay.kitsu.domain.model.TrackCue
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class CueSplitterTest {

    @TempDir
    lateinit var folder: File

    // ── Cutting ──────────────────────────────────────────────────────────────

    @Test
    fun `each track ends where the next starts and the last at the end of the image`() {
        val tracks = image().splitBy(binding(sheet(0L, 286_000L, 563_400L)))

        assertEquals(
            listOf(
                TrackCue(1, 0L, 286_000_000L, SHEET_PATH),
                TrackCue(2, 286_000_000L, 563_400_000L, SHEET_PATH),
                TrackCue(3, 563_400_000L, null, SHEET_PATH),
            ),
            tracks?.map { it.cue },
        )
        assertEquals(listOf(286_000L, 277_400L, IMAGE_LENGTH_MS - 563_400L), tracks?.map { it.duration })
    }

    @Test
    fun `the sheet's text wins over the image's tags, which describe the whole disc`() {
        val sheet = sheet(0L, 100_000L).copy(
            remarks = mapOf("DATE" to "1988-01-05", "GENRE" to "Post-punk", "DISCNUMBER" to "2/2"),
        )

        val first = requireNotNull(image().splitBy(binding(sheet))).first()

        assertEquals("Song 1", first.title)
        assertEquals("Кино", first.artist)
        assertEquals("Кино", first.albumArtist)
        assertEquals("Группа крови", first.album)
        assertEquals(1988, first.year)
        assertEquals("Post-punk", first.genre)
        assertEquals(2, first.discNumber)
        assertEquals(1, first.trackNumber)
    }

    @Test
    fun `a track's songwriter, else the sheet's, is its composer`() {
        val tracks = listOf(
            CueTrack(1, null, null, 0L, emptyMap(), songwriter = "Юрий Каспарян"),
            CueTrack(2, null, null, 60_000L, emptyMap()),
        )
        val sheet = CueSheet(null, null, emptyMap(), emptyList(), songwriter = "Виктор Цой")

        val split = requireNotNull(image().splitBy(CueBinding(SHEET_PATH, 0L, sheet, tracks)))

        assertEquals(listOf("Юрий Каспарян", "Виктор Цой"), split.map { it.composer })
    }

    @Test
    fun `what the sheet leaves out comes from the image's tags`() {
        val bare = CueSheet(null, null, emptyMap(), emptyList())
        val tracks = listOf(CueTrack(1, null, null, 0L, emptyMap()), CueTrack(2, null, "Guest", 60_000L, emptyMap()))

        val split = requireNotNull(image().splitBy(CueBinding(SHEET_PATH, 0L, bare, tracks)))

        assertEquals(listOf("image #01", "image #02"), split.map { it.title })
        assertEquals(listOf("Tagged artist", "Guest"), split.map { it.artist })
        assertEquals("Tagged album", split.first().album)
    }

    @Test
    fun `a sheet that does not fit the image leaves it whole`() {
        assertNull(image().splitBy(binding(sheet(0L))))
        assertNull(image().splitBy(binding(sheet(0L, IMAGE_LENGTH_MS + 1_000L))))
    }

    @Test
    fun `an edited sheet counts as a change to every track it cuts`() {
        val tracks = image().splitBy(binding(sheet(0L, 100_000L)).copy(sheetModified = IMAGE_MODIFIED_AT + 5))

        assertEquals(listOf(IMAGE_MODIFIED_AT + 5, IMAGE_MODIFIED_AT + 5), tracks?.map { it.dateModified })
    }

    // ── Finding the sheet ────────────────────────────────────────────────────

    @Test
    fun `a sheet naming the WAV the ripper wrote still finds the FLAC beside it`() {
        val flac = File(folder, "CDImage.flac").also { it.writeText("x") }
        File(folder, "CDImage.cue").writeText(sheetText("CDImage.wav"))

        val binding = CueSheetIndex().bindingFor(flac.path)

        assertEquals(File(folder, "CDImage.cue").path, binding?.sheetPath)
        assertEquals(3, binding?.tracks?.size)
    }

    @Test
    fun `a one-file sheet naming a file that is not there takes the folder's only image`() {
        val flac = File(folder, "Kino - 1988 - Gruppa krovi.flac").also { it.writeText("x") }
        File(folder, "album.cue").writeText(sheetText("Range.wav"))

        assertEquals(3, CueSheetIndex().bindingFor(flac.path)?.tracks?.size)
    }

    @Test
    fun `of two sheets claiming one image the one named after it wins`() {
        val flac = File(folder, "album.flac").also { it.writeText("x") }
        File(folder, "album (utf8).cue").writeText(sheetText("album.flac", title = "Other"))
        File(folder, "album.cue").writeText(sheetText("album.flac"))

        assertEquals(File(folder, "album.cue").path, CueSheetIndex().bindingFor(flac.path)?.sheetPath)
    }

    @Test
    fun `of two sheets claiming one image a broken one gives way`() {
        val flac = File(folder, "album.flac").also { it.writeText("x") }
        File(folder, "album.cue").writeText(sheetText("album.flac").replace("TRACK 01", "TRACK 00"))
        File(folder, "album (utf8).cue").writeText(sheetText("album.flac"))

        assertEquals(File(folder, "album (utf8).cue").path, CueSheetIndex().bindingFor(flac.path)?.sheetPath)
    }

    @Test
    fun `a file no sheet names is not bound`() {
        File(folder, "album.flac").writeText("x")
        val bonus = File(folder, "bonus.mp3").also { it.writeText("x") }
        File(folder, "album.cue").writeText(sheetText("album.flac"))

        assertNull(CueSheetIndex().bindingFor(bonus.path))
    }

    @Test
    fun `a windows-1251 sheet beside its image is read as Cyrillic`() {
        val flac = File(folder, "album.flac").also { it.writeText("x") }
        File(folder, "album.cue").writeBytes(sheetText("album.flac").toByteArray(Charset.forName("windows-1251")))

        assertEquals("Группа крови", CueSheetIndex().bindingFor(flac.path)?.sheet?.title)
    }

    @Test
    fun `a FLAC carrying its sheet as a CUESHEET comment is cut by it`() {
        val flac = File(folder, "image.flac").also { it.writeBytes(imageWithSheetInside()) }

        val binding = CueSheetIndex().bindingFor(flac.path)

        assertEquals(flac.path, binding?.sheetPath)
        assertEquals("Группа крови", binding?.sheet?.title)
        assertEquals(listOf(0L, 286_000_000L, 563_400_000L), binding?.tracks?.map { it.startUs })
    }

    @Test
    fun `a FLAC with only the format's own CUESHEET block is cut at its offsets`() {
        val flac = File(folder, "image.flac").also { it.writeBytes(flacWithCueBlock(listOf(0L, 44_100L * 60))) }

        val binding = CueSheetIndex().bindingFor(flac.path)

        assertEquals(listOf(0L, 60_000_000L), binding?.tracks?.map { it.startUs })
        assertEquals(listOf(null, null), binding?.tracks?.map { it.title })
    }

    @Test
    fun `a CUESHEET offset off the millisecond grid keeps its sample`() {
        val offset = 44_100L * 60 + 1
        val flac = File(folder, "image.flac").also { it.writeBytes(flacWithCueBlock(listOf(0L, offset))) }

        val startUs = requireNotNull(CueSheetIndex().bindingFor(flac.path)).tracks.last().startUs

        assertEquals(offset, (startUs * 44_100 + 500_000) / 1_000_000)
    }

    @Test
    fun `a sheet's encoding is told as the reader decided it, with its byte-order mark`() {
        val legacy = File(folder, "legacy.cue").also {
            it.writeBytes(sheetText("a.flac").toByteArray(Charset.forName("windows-1251")))
        }
        val marked = File(folder, "marked.cue").also {
            it.writeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + sheetText("b.flac").toByteArray())
        }

        assertEquals(CueEncoding("windows-1251", byteOrderMark = false), readCueSheetEncoding(legacy))
        assertEquals(CueEncoding("UTF-8", byteOrderMark = true), readCueSheetEncoding(marked))
        assertNull(readCueSheetEncoding(File(folder, "missing.cue")))
    }

    @Test
    fun `an embedded CUESHEET comment is handed to an edit as it is`() {
        val flac = File(folder, "image.flac").also { it.writeBytes(imageWithSheetInside()) }

        assertEquals(sheetText("image.wav"), readEmbeddedCueSheetText(flac))
    }

    @Test
    fun `a CUESHEET block on CD frames is written out as a sheet that cuts the same`() {
        val flac = File(folder, "image.flac").also { it.writeBytes(flacWithCueBlock(listOf(0L, 44_100L * 60))) }

        val sheet = requireNotNull(parseCueSheet(requireNotNull(readEmbeddedCueSheetText(flac))))

        assertEquals("image.flac", sheet.files.single().name)
        assertEquals(
            CueSheetIndex().bindingFor(flac.path)?.tracks?.map { it.startUs },
            sheet.files.single().tracks.map { it.startUs },
        )
    }

    @Test
    fun `a CUESHEET block off the CD frame grid gives no text, which would move a boundary`() {
        val flac = File(folder, "image.flac").also { it.writeBytes(flacWithCueBlock(listOf(0L, 44_100L * 60 + 1))) }

        assertNull(readEmbeddedCueSheetText(flac))
    }

    @Test
    fun `an external sheet wins over the one inside the image`() {
        val flac = File(folder, "image.flac").also { it.writeBytes(imageWithSheetInside()) }
        File(folder, "image.cue").writeText(sheetText("image.flac", title = "External"))

        assertEquals("External", CueSheetIndex().bindingFor(flac.path)?.sheet?.title)
    }

    @Test
    fun `a file that is not FLAC is not opened for an embedded sheet`() {
        val mp3 = File(folder, "song.mp3").also { it.writeBytes(flacWithComment("CUESHEET=" + sheetText("x.wav"))) }

        assertNull(CueSheetIndex().bindingFor(mp3.path))
    }

    @Test
    fun `split leaves files without a sheet as they were`() {
        val plain = image().copy(filePath = File(folder, "plain.flac").path)

        assertEquals(listOf(plain), CueSplitter().split(listOf(plain)))
    }

    private fun image() = ScannedTrackData(
        title = "Whole image",
        artist = "Tagged artist",
        album = "Tagged album",
        duration = IMAGE_LENGTH_MS,
        filePath = "/music/image.flac",
        fileName = "image.flac",
        fileSize = 1L,
        folderPath = "/music",
        dateModified = IMAGE_MODIFIED_AT,
    )

    private fun sheet(vararg startsMs: Long) = CueSheet(
        title = "Группа крови",
        performer = "Кино",
        remarks = emptyMap(),
        files = listOf(
            CueFile(
                "image.flac",
                startsMs.mapIndexed { index, startMs ->
                    CueTrack(index + 1, "Song ${index + 1}", null, startMs * 1_000L, emptyMap())
                },
            ),
        ),
    )

    private fun binding(sheet: CueSheet) = CueBinding(SHEET_PATH, 0L, sheet, sheet.files.single().tracks)

    private fun sheetText(file: String, title: String = "Группа крови") = """
        PERFORMER "Кино"
        TITLE "$title"
        FILE "$file" WAVE
          TRACK 01 AUDIO
            TITLE "Группа крови"
            INDEX 01 00:00:00
          TRACK 02 AUDIO
            TITLE "Закрой за мной дверь, я ухожу"
            INDEX 01 04:46:00
          TRACK 03 AUDIO
            TITLE "Война"
            INDEX 01 09:23:30
    """.trimIndent()

    private fun imageWithSheetInside() = flacWithComment("CUESHEET=" + sheetText("image.wav"))

    private fun flacWithCueBlock(trackOffsets: List<Long>): ByteArray {
        val tracks = trackOffsets.mapIndexed { index, offset -> offset to index + 1 } +
            (trackOffsets.last() + 1L to LEAD_OUT)
        val body = ByteBuffer.allocate(CUESHEET_HEADER + tracks.size * (TRACK_SIZE + INDEX_SIZE))
            .order(ByteOrder.BIG_ENDIAN)
        body.position(CUESHEET_HEADER - 1)
        body.put(tracks.size.toByte())
        for ((offset, number) in tracks) {
            body.putLong(offset).put(number.toByte()).put(ByteArray(12)).put(0).put(ByteArray(13))
            if (number == LEAD_OUT) {
                body.put(0)
            } else {
                body.put(1).putLong(0L).put(1).put(ByteArray(3))
            }
        }
        return flac(5 to body.array().copyOf(body.position()))
    }

    private companion object {
        const val SHEET_PATH = "/music/image.cue"
        const val IMAGE_LENGTH_MS = 2_400_000L
        const val IMAGE_MODIFIED_AT = 1_700_000_000_000L
        const val CUESHEET_HEADER = 128 + 8 + 1 + 258 + 1
        const val TRACK_SIZE = 8 + 1 + 12 + 1 + 13 + 1
        const val INDEX_SIZE = 8 + 1 + 3
        const val LEAD_OUT = 170
    }
}
