package dev.loklifay.kitsu.domain.service.trim

import dev.loklifay.kitsu.domain.service.FileTagWriter
import dev.loklifay.kitsu.domain.service.TrackMetadataUpdate
import dev.loklifay.kitsu.domain.service.replace.FileReplacer
import dev.loklifay.kitsu.domain.service.replace.ReplaceJournal
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * MediaMuxer writes `moov/meta` QuickTime-style, which jaudiotagger refuses. The fixture swaps the
 * ffmpeg file's `udta` for the byte-exact `moov` tail of such a file (vendor `udta`, then `meta`).
 */
class MuxerBoxesTest {

    private val workDir = Files.createTempDirectory("kitsu-muxer").toFile()
    private val writer = FileTagWriter(FileReplacer(workDir, null, ReplaceJournal(File(workDir, "journal"))))
    private val scratch = mutableListOf<File>()

    @AfterEach
    fun tearDown() {
        scratch.forEach { it.delete() }
        workDir.deleteRecursively()
    }

    @Test
    fun `jaudiotagger cannot read the muxer's file as it is`() {
        val file = muxerLikeFile()

        assertThrows(Exception::class.java) { AudioFileIO.read(file) }
    }

    @Test
    fun `without them the file takes the source's tags`() = runTest {
        val source = fixture()
        writer.write(source.path, null, TrackMetadataUpdate(title = "Be a flower", artist = "Sati Akura"))
        val target = muxerLikeFile()

        assertTrue(MuxerBoxes.strip(target))
        assertTrue(writer.copyTags(source, target))

        val tag = AudioFileIO.read(target).tag
        assertEquals("Be a flower", tag.getFirst(FieldKey.TITLE))
        assertEquals("Sati Akura", tag.getFirst(FieldKey.ARTIST))
    }

    @Test
    fun `only the muxer's boxes go, and moov shrinks by exactly their size`() {
        val target = muxerLikeFile()
        val before = target.readBytes()

        MuxerBoxes.strip(target)

        val after = target.readBytes()
        val moovAt = topLevelOffset(after, "moov")
        val removed = MUXER_UDTA.size + MUXER_META.size
        assertEquals(before.size - removed, after.size)
        assertEquals(ByteBuffer.wrap(before, moovAt, 4).int - removed, ByteBuffer.wrap(after, moovAt, 4).int)
        assertArrayEquals(before.copyOfRange(0, moovAt), after.copyOfRange(0, moovAt))
        assertTrue(MuxerBoxes.layout(target).endsWith("[mvhd,trak]"))
    }

    @Test
    fun `an ISO meta box is left alone`() {
        val file = fixture()
        val before = file.readBytes()

        assertFalse(MuxerBoxes.strip(file))

        assertArrayEquals(before, file.readBytes())
    }

    /** The fixture stores `moov` last and `udta` last in it, so the swap moves no chunk offset. */
    private fun muxerLikeFile(): File {
        val bytes = fixture().readBytes()
        val moovAt = topLevelOffset(bytes, "moov")
        val udtaAt = bytes.size - UDTA_SIZE
        check(String(bytes, udtaAt + 4, 4, Charsets.ISO_8859_1) == "udta") { "the fixture's udta is expected last" }
        val tail = MUXER_UDTA + MUXER_META
        val rebuilt = bytes.copyOfRange(0, udtaAt) + tail
        ByteBuffer.wrap(rebuilt).putInt(moovAt, rebuilt.size - moovAt)
        return File.createTempFile("kitsu-muxer", ".m4a").also {
            scratch += it
            it.writeBytes(rebuilt)
        }
    }

    private fun topLevelOffset(bytes: ByteArray, type: String): Int {
        var offset = 0
        while (offset + 8 <= bytes.size) {
            val size = ByteBuffer.wrap(bytes, offset, 4).int
            if (String(bytes, offset + 4, 4, Charsets.ISO_8859_1) == type) return offset
            offset += size
        }
        error("no $type box")
    }

    private fun fixture(): File {
        val source = requireNotNull(javaClass.getResourceAsStream("/tagfixtures/silence.m4a"))
        val copy = File.createTempFile("kitsu-fixture", ".m4a").also { scratch += it }
        source.use { input -> copy.outputStream().use(input::copyTo) }
        return copy
    }

    private companion object {
        /** The size of the fixture's own `udta`, which holds its ISO `meta`. */
        const val UDTA_SIZE = 97

        val MUXER_UDTA = hex(
            "00000044756474610000001053444c4e5345515f504c415900000010736d726454525545424c5545" +
                "0000001c736d746100000000000000106d646c6e534d2d5339333842",
        )

        val MUXER_META = hex(
            "000000766d6574610000002168646c7200000000000000006d647461000000000000000000000000" +
                "000000002b6b65797300000000000000010000001b6d647461636f6d2e616e64726f69642e7665" +
                "7273696f6e00000022696c73740000001a00000001000000126461746100000001000000003136",
        )

        fun hex(text: String): ByteArray = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
