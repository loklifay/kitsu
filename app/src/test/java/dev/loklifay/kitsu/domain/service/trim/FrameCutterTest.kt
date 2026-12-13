package dev.loklifay.kitsu.domain.service.trim

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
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

    /** 150 000 AAC frames are 58 minutes; truncating each to whole microseconds drifts by 0.14 s. */
    @Test
    fun `a cut far into a long stream lands on the nearest frame`() {
        val aac = List(150_000) { AdtsFrame(offset = it, size = 1, samples = 1024, sampleRate = 44_100) }
        val cut = 3_300_000_000L
        val hour = 3_600_000_000L

        assertEquals(142_119, aac.kept(TrimPlan.of(hour, cut, hour)).first().offset)
        assertEquals(142_118, aac.kept(TrimPlan.of(hour, 0, cut)).last().offset)
        val middle = aac.kept(TrimPlan.of(hour, 0, hour, cuts = listOf(cut..cut + 10_000_000)))
        assertEquals(431, aac.size - middle.size)
        val fast = aac.map { it.copy(sampleRate = 48_000) }
        assertEquals(140_625, fast.kept(TrimPlan.of(hour, 3_000_000_000L, hour)).first().offset)
    }

    @Test
    fun `a stream that changes its rate is timed by each frame's own`() {
        val alternating = List(100_000) {
            AdtsFrame(offset = it, size = 1, samples = 1024, sampleRate = if (it % 2 == 0) 44_100 else 22_050)
        }
        val pairUs = 3 * 1024 * 1_000_000.0 / 44_100
        val cut = (40_000 * pairUs).toLong()

        assertEquals(80_000, alternating.kept(TrimPlan.edges(4_000_000_000L, cut, 0)).first().offset)
    }

    @Test
    fun `a flac with a damaged frame in the middle is refused rather than cut to what precedes it`() {
        val source = fixture("tone.flac")
        val bytes = source.readBytes()
        val frames = FlacCutter.parse(ByteBuffer.wrap(bytes)).frames
        val damaged = frames[frames.size / 2].let { it.offset + it.size / 2 }
        bytes[damaged] = (bytes[damaged].toInt() xor 0xFF).toByte()
        source.writeBytes(bytes)

        assertThrows(UnsupportedTrimException::class.java) {
            FlacCutter.cut(source, scratchFile(".flac"), TrimPlan.edges(TWO_SECONDS, 0, HALF_SECOND))
        }
    }

    @Test
    fun `a flac may end in an ID3v1 tag, but in nothing else unknown`() {
        val audio = fixture("tone.flac").readBytes()
        val frames = FlacCutter.parse(ByteBuffer.wrap(audio)).frames.size
        val tagged = audio + "TAG".toByteArray() + ByteArray(125)

        assertEquals(frames, FlacCutter.parse(ByteBuffer.wrap(tagged)).frames.size)
        listOf(ByteArray(2), ByteArray(125), "APETAGEX".toByteArray()).forEach { tail ->
            assertThrows(UnsupportedTrimException::class.java) { FlacCutter.parse(ByteBuffer.wrap(audio + tail)) }
        }
    }

    /** 8 kHz 16-bit mono where every sample is its own number, between chunks of odd sizes. */
    @Test
    fun `a wav is written in small pieces, with its samples and odd chunks intact`() {
        val samples = ByteArray(1_920_000) { index -> (index / 2 shr (index % 2 * 8)).toByte() }
        val picture = ByteArray(200_001) { it.toByte() }
        val body = "WAVE".toByteArray() + chunk("fmt ", WAV_FORMAT) + chunk("fact", ByteArray(5) { 7 }) +
            chunk("id3 ", picture) + chunk("data", samples)
        val out = PieceRecorder()

        WavCutter.cut(SourceBytes.of(chunk("RIFF", body)), out, TrimPlan.edges(120_000_000, 1_000_000, 0))

        val kept = samples.copyOfRange(16_000, samples.size)
        val fact = ByteArray(5) { 7 }.also { it.putU32le(0, kept.size / 2L) }
        val expected = "WAVE".toByteArray() + chunk("fmt ", WAV_FORMAT) + chunk("fact", fact) +
            chunk("id3 ", picture) + chunk("data", kept)
        assertArrayEquals(chunk("RIFF", expected), out.toByteArray())
        assertTrue(out.largest <= 64 * 1024, "wrote ${out.largest} bytes at once")
    }

    private fun List<AdtsFrame>.kept(plan: TrimPlan) = keptBy(plan, { it.samples }, { it.sampleRate })

    private fun chunk(id: String, data: ByteArray): ByteArray =
        id.toByteArray() + ByteArray(4).also { it.putU32le(0, data.size.toLong()) } + data + ByteArray(data.size % 2)

    private class PieceRecorder : ByteArrayOutputStream() {
        var largest = 0
            private set

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            largest = maxOf(largest, length)
            super.write(bytes, offset, length)
        }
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
        val output = scratchFile(".${name.substringAfterLast('.')}")
        cutter.cut(fixture(name), output, plan)
        return output
    }

    private fun scratchFile(suffix: String): File = File.createTempFile("trimmed", suffix).also { scratch += it }

    private fun fixture(name: String): File {
        val stream = requireNotNull(javaClass.getResourceAsStream("/trimfixtures/$name")) { "missing $name" }
        val file = File.createTempFile("fixture", ".${name.substringAfterLast('.')}").also { scratch += it }
        file.outputStream().use { out -> stream.use { it.copyTo(out) } }
        return file
    }

    private companion object {
        const val TWO_SECONDS = 2_000_000L
        const val HALF_SECOND = 500_000L

        /** PCM, mono, 8 000 Hz, 16 000 bytes a second, 2-byte blocks of 16 bits. */
        val WAV_FORMAT = byteArrayOf(1, 0, 1, 0, 0x40, 0x1F, 0, 0, 0x80.toByte(), 0x3E, 0, 0, 2, 0, 16, 0)
    }
}
