package dev.loklifay.kitsu.domain.service.trim

import java.io.File
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Cuts the 2 s tone fixtures (22.05 kHz mono, made with ffmpeg: a 64 kbps CBR file with an ID3v2
 * tag and a cover, and a VBR one) and reads the result back frame by frame.
 */
class Mp3CutterTest {

    private val scratch = mutableListOf<File>()

    @AfterEach
    fun tearDown() {
        scratch.forEach { it.delete() }
    }

    @Test
    fun `half a second off the start leaves the rest of the frames`() {
        val source = fixture("tone_cbr.mp3")
        val before = Mp3Cutter.parse(source.readBytes())

        val output = cut(source, TrimPlan.edges(sourceDurationUs = TWO_SECONDS, headUs = HALF_SECOND, tailUs = 0))

        val after = Mp3Cutter.parse(output.readBytes())
        val frameUs = FRAME_SAMPLES * 1_000_000L / SAMPLE_RATE
        val removed = before.frames.size - after.frames.size
        assertEquals((HALF_SECOND + frameUs / 2) / frameUs, removed.toLong())
    }

    @Test
    fun `the tag and the cover come through untouched`() {
        val plan = TrimPlan.edges(TWO_SECONDS, headUs = HALF_SECOND, tailUs = HALF_SECOND)
        val output = cut(fixture("tone_cbr.mp3"), plan)

        val tag = AudioFileIO.read(output).tag
        assertEquals("Тон", tag.getFirst(FieldKey.TITLE))
        assertNotNull(tag.firstArtwork)
    }

    @Test
    fun `a VBR file's info frame counts only the frames kept`() {
        val output = cut(fixture("tone_vbr.mp3"), TrimPlan.edges(TWO_SECONDS, headUs = 0, tailUs = HALF_SECOND))

        val bytes = output.readBytes()
        val layout = Mp3Cutter.parse(bytes)
        val info = requireNotNull(layout.infoFrame) { "the VBR fixture carries a Xing frame" }
        val tagAt = (info.offset until info.offset + info.size)
            .first { bytes.startsWith("Xing", it) || bytes.startsWith("Info", it) }
        assertEquals(layout.frames.size.toLong(), bytes.u32(tagAt + 8))
        assertEquals((info.size + layout.frames.sumOf { it.size }).toLong(), bytes.u32(tagAt + 12))
    }

    @Test
    fun `a piece cut from the middle shortens the file by that much`() {
        val source = fixture("tone_cbr.mp3")
        val before = Mp3Cutter.parse(source.readBytes()).frames.size

        val output = cut(source, TrimPlan.of(TWO_SECONDS, 0, TWO_SECONDS, cuts = listOf(HALF_SECOND..HALF_SECOND * 3)))

        val after = Mp3Cutter.parse(output.readBytes()).frames.size
        assertTrue(before - after in 37..39, "removed ${before - after} frames of 26 ms for a second")
    }

    private fun cut(source: File, plan: TrimPlan): File {
        val output = File.createTempFile("trimmed", ".mp3").also { scratch += it }
        Mp3Cutter.cut(source, output, plan)
        return output
    }

    private fun fixture(name: String): File {
        val stream = requireNotNull(javaClass.getResourceAsStream("/trimfixtures/$name")) { "missing $name" }
        val file = File.createTempFile("fixture", ".mp3").also { scratch += it }
        file.outputStream().use { out -> stream.use { it.copyTo(out) } }
        return file
    }

    private companion object {
        const val TWO_SECONDS = 2_000_000L
        const val HALF_SECOND = 500_000L
        const val SAMPLE_RATE = 22_050
        const val FRAME_SAMPLES = 576
    }
}
