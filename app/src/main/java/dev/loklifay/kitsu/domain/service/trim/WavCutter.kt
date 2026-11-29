package dev.loklifay.kitsu.domain.service.trim

import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Cuts PCM or float WAV to the sample. Every chunk but `data` (`fmt `, `LIST` tags, an `id3 `
 * chunk with its cover) is copied as it is; `fact` gets the new sample count.
 */
internal object WavCutter : LosslessCutter {

    private class Chunk(val id: String, val dataOffset: Int, val size: Int)

    private class WavLayout(val chunks: List<Chunk>, val audio: Chunk, val sampleRate: Long, val blockAlign: Int)

    override fun cut(source: File, target: File, plan: TrimPlan) {
        RandomAccessFile(source, "r").use { file ->
            val data = file.channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length()).order(ByteOrder.LITTLE_ENDIAN)
            val layout = layout(data)
            val ranges = keptRanges(plan, layout)
            val keptFrames = ranges.sumOf { it.last - it.first + 1 }
            if (keptFrames == 0L) throw NothingLeftToKeepException()
            target.outputStream().buffered().use { out -> write(out, data, layout, ranges, keptFrames) }
        }
    }

    private fun layout(data: ByteBuffer): WavLayout {
        val chunks = chunks(data)
        val format = chunks.firstOrNull { it.id == "fmt " }
        val audio = chunks.firstOrNull { it.id == "data" }
        if (format == null || audio == null) throw UnsupportedTrimException("No fmt or data chunk")
        val formatTag = data.getShort(format.dataOffset).toInt() and SHORT_MASK
        if (formatTag !in SUPPORTED_FORMATS) throw UnsupportedTrimException("WAV format $formatTag")
        return WavLayout(
            chunks = chunks,
            audio = audio,
            sampleRate = data.getInt(format.dataOffset + SAMPLE_RATE_AT).toLong(),
            blockAlign = data.getShort(format.dataOffset + BLOCK_ALIGN_AT).toInt() and SHORT_MASK,
        )
    }

    private fun keptRanges(plan: TrimPlan, layout: WavLayout): List<LongRange> {
        val total = (layout.audio.size / layout.blockAlign).toLong()
        return plan.spans.map { span ->
            val first = (span.startUs * layout.sampleRate / MICROS_PER_SECOND).coerceIn(0, total)
            val last = if (span.endUs == TrimPlan.OPEN_END) {
                total
            } else {
                (span.endUs * layout.sampleRate / MICROS_PER_SECOND).coerceIn(first, total)
            }
            first until last
        }.filter { !it.isEmpty() }
    }

    private fun write(
        out: OutputStream,
        data: ByteBuffer,
        layout: WavLayout,
        ranges: List<LongRange>,
        keptFrames: Long,
    ) {
        val dataSize = keptFrames * layout.blockAlign
        val body = layout.chunks.sumOf { chunk ->
            val size = if (chunk === layout.audio) dataSize else chunk.size.toLong()
            CHUNK_HEADER + size + size % 2
        }
        out.write(header("RIFF", RIFF_FORM_TYPE_SIZE + body))
        out.write("WAVE".toByteArray(Charsets.US_ASCII))
        for (chunk in layout.chunks) {
            if (chunk === layout.audio) {
                out.write(header("data", dataSize))
                for (range in ranges) {
                    val from = layout.audio.dataOffset + (range.first * layout.blockAlign).toInt()
                    out.write(data.bytes(from, ((range.last - range.first + 1) * layout.blockAlign).toInt()))
                }
                if (dataSize % 2 == 1L) out.write(0)
            } else {
                val payload = data.bytes(chunk.dataOffset, chunk.size)
                if (chunk.id == "fact" && chunk.size >= Int.SIZE_BYTES) payload.putU32le(0, keptFrames)
                out.write(header(chunk.id, chunk.size.toLong()))
                out.write(payload)
                if (chunk.size % 2 == 1) out.write(0)
            }
        }
    }

    private fun chunks(data: ByteBuffer): List<Chunk> {
        val limit = data.limit()
        val riff = limit >= RIFF_HEADER && data.ascii(0) == "RIFF" && data.ascii(RIFF_FORM_TYPE_AT) == "WAVE"
        if (!riff) throw UnsupportedTrimException("Not a RIFF WAVE file")
        val chunks = ArrayList<Chunk>()
        var position = RIFF_HEADER
        while (position + CHUNK_HEADER <= limit) {
            val id = data.ascii(position)
            val declared = data.getInt(position + Int.SIZE_BYTES).toLong() and UINT_MASK
            // A streamed or oversized file leaves the data size wrong; the bytes present are what counts.
            val size = declared.coerceAtMost((limit - position - CHUNK_HEADER).toLong()).toInt()
            chunks += Chunk(id, position + CHUNK_HEADER, size)
            position += CHUNK_HEADER + size + size % 2
        }
        return chunks
    }

    private fun header(id: String, size: Long): ByteArray =
        id.toByteArray(Charsets.US_ASCII) + ByteArray(Int.SIZE_BYTES).also { it.putU32le(0, size) }

    private fun ByteBuffer.ascii(at: Int): String = String(bytes(at, Int.SIZE_BYTES), Charsets.US_ASCII)

    private fun ByteBuffer.bytes(at: Int, length: Int): ByteArray = ByteArray(length).also { target ->
        duplicate().apply { position(at) }.get(target)
    }

    private const val RIFF_HEADER = 12
    private const val RIFF_FORM_TYPE_AT = 8
    private const val RIFF_FORM_TYPE_SIZE = 4L
    private const val CHUNK_HEADER = 8
    private const val SAMPLE_RATE_AT = 4
    private const val BLOCK_ALIGN_AT = 12
    private const val SHORT_MASK = 0xFFFF
    private const val UINT_MASK = 0xFFFFFFFFL

    /** PCM, IEEE float and the extensible header, whose sub-format is one of those two in practice. */
    private val SUPPORTED_FORMATS = setOf(1, 3, 0xFFFE)
}
