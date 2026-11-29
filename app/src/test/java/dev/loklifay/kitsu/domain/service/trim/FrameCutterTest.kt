package dev.loklifay.kitsu.domain.service.trim

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The FLAC, WAV and ADTS cutters on 2 s tone fixtures made with ffmpeg. What is checked is what a
 * decoder or a tagger reads back: sample counts, frame numbering, and the tags and cover.
 */
class FrameCutterTest {

    private val scratch = mutableListOf<File>()

    @AfterEach
    fun tearDown() {
        scratch.forEach { it.delete() }
    }

    @Test
    fun `flac keeps its tags and cover and counts only the kept samples`() {
        val output = cut(FlacCutter, "tone.flac", TrimPlan.edges(TWO_SECONDS, headUs = HALF_SECOND, tailUs = 0))

        val tag = AudioFileIO.read(output).tag
        assertEquals("Тон", tag.getFirst(FieldKey.TITLE))
        assertNotNull(tag.firstArtwork)
        val layout = flacLayout(output)
        val streamInfo = layout.blocks.first()
        val totalSamples = ((streamInfo.u8(4 + 13) and 0x0F).toLong() shl 32) or streamInfo.u32(4 + 14)
        assertEquals(layout.frames.sumOf { it.blockSize.toLong() }, totalSamples)
    }

    @Test
    fun `flac frames are renumbered from zero and pass their checksums`() {
        val source = fixture("tone.flac")
        val before = flacLayout(source).frames.size

        val plan = TrimPlan.edges(TWO_SECONDS, headUs = HALF_SECOND, tailUs = HALF_SECOND)
        val output = cut(FlacCutter, "tone.flac", plan)

        val frames = flacLayout(output).frames
        assertTrue(frames.size in 1 until before)
        val bytes = output.readBytes()
        frames.forEachIndexed { index, frame ->
            val number = bytes.copyOfRange(frame.offset + 4, frame.offset + 5)
            assertArrayEquals(FlacCodec.utf8Number(index.toLong()), number)
        }
    }

    @Test
    fun `wav is cut to the sample and keeps its other chunks`() {
        val source = fixture("tone.wav")
        val output = cut(WavCutter, "tone.wav", TrimPlan.edges(TWO_SECONDS, HALF_SECOND, HALF_SECOND))

        val bytes = output.readBytes()
        val dataAt = (12 until bytes.size - 4).first { bytes.startsWith("data", it) }
        // One second of 8 kHz 16-bit mono.
        assertEquals(16_000L, bytes.u32le(dataAt + 4))
        assertEquals(bytes.size - 8L, bytes.u32le(4))
        // The LIST chunk is copied byte for byte, so the title reads back exactly as the source's does.
        val title = AudioFileIO.read(source).tag.getFirst(FieldKey.TITLE)
        assertEquals(title, AudioFileIO.read(output).tag.getFirst(FieldKey.TITLE))
    }

    @Test
    fun `adts drops the frames outside the plan`() {
        val source = fixture("tone.aac")

        val plan = TrimPlan.of(TWO_SECONDS, 0, TWO_SECONDS, cuts = listOf(0L..HALF_SECOND))
        val output = cut(AdtsCutter, "tone.aac", plan)

        val before = adtsFrames(source.readBytes())
        val after = adtsFrames(output.readBytes())
        // 1024 samples at 22.05 kHz: 46 ms a frame, about eleven in half a second.
        assertTrue(before - after in 10..12, "removed ${before - after} frames")
    }

    private fun adtsFrames(bytes: ByteArray): Int {
        var count = 0
        var position = 0
        while (true) {
            val frame = AdtsCutter.frameAt(bytes, position) ?: return count
            count++
            position += frame.size
        }
    }

    private fun flacLayout(file: File): FlacLayout = RandomAccessFile(file, "r").use {
        FlacCutter.parse(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()))
    }

    private fun cut(cutter: LosslessCutter, name: String, plan: TrimPlan): File {
        val output = File.createTempFile("trimmed", ".${name.substringAfterLast('.')}").also { scratch += it }
        cutter.cut(fixture(name), output, plan)
        return output
    }

    private fun fixture(name: String): File {
        val stream = requireNotNull(javaClass.getResourceAsStream("/trimfixtures/$name")) { "missing $name" }
        val file = File.createTempFile("fixture", ".${name.substringAfterLast('.')}").also { scratch += it }
        file.outputStream().use { out -> stream.use { it.copyTo(out) } }
        return file
    }

    private companion object {
        const val TWO_SECONDS = 2_000_000L
        const val HALF_SECOND = 500_000L
    }
}
