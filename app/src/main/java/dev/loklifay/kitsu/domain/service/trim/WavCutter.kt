package dev.loklifay.kitsu.domain.service.trim

import java.io.File
import java.io.OutputStream

/**
 * Cuts PCM or float WAV to the sample. Every chunk but `data` (`fmt `, `LIST` tags, an `id3 `
 * chunk with its cover) is copied as it is; `fact` gets the new sample count.
 */
internal object WavCutter : LosslessCutter {

    private class Chunk(val id: String, val dataOffset: Int, val size: Int)

    private class WavLayout(val chunks: List<Chunk>, val audio: Chunk, val sampleRate: Long, val blockAlign: Int)

    override fun cut(source: File, target: File, plan: TrimPlan) = SourceBytes.mapped(source) { data ->
        target.outputStream().buffered().use { out -> cut(data, out, plan) }
    }

    fun cut(data: SourceBytes, out: OutputStream, plan: TrimPlan) {
        val layout = layout(data)
        val ranges = keptRanges(plan, layout)
        val keptFrames = ranges.sumOf { it.last - it.first + 1 }
        if (keptFrames == 0L) throw NothingLeftToKeepException()
        write(out, data, layout, ranges, keptFrames)
    }

    private fun layout(data: SourceBytes): WavLayout {
        val chunks = chunks(data)
        val format = chunks.firstOrNull { it.id == "fmt " }
        val audio = chunks.firstOrNull { it.id == "data" }
        if (format == null || audio == null) throw UnsupportedTrimException("No fmt or data chunk")
        val formatTag = data.u16le(format.dataOffset)
        if (formatTag !in SUPPORTED_FORMATS) throw UnsupportedTrimException("WAV format $formatTag")
        return WavLayout(
            chunks = chunks,
            audio = audio,
            sampleRate = data.u32le(format.dataOffset + SAMPLE_RATE_AT),
            blockAlign = data.u16le(format.dataOffset + BLOCK_ALIGN_AT),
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
        data: SourceBytes,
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
                    data.writeTo(out, from, ((range.last - range.first + 1) * layout.blockAlign).toInt())
                }
                if (dataSize % 2 == 1L) out.write(0)
            } else {
                out.write(header(chunk.id, chunk.size.toLong()))
                val counted = if (chunk.id == "fact" && chunk.size >= Int.SIZE_BYTES) Int.SIZE_BYTES else 0
                if (counted > 0) out.write(ByteArray(counted).also { it.putU32le(0, keptFrames) })
                data.writeTo(out, chunk.dataOffset + counted, chunk.size - counted)
                if (chunk.size % 2 == 1) out.write(0)
            }
        }
    }

    private fun chunks(data: SourceBytes): List<Chunk> {
        val limit = data.size
        val riff = limit >= RIFF_HEADER && data.startsWith("RIFF") && data.startsWith("WAVE", RIFF_FORM_TYPE_AT)
        if (!riff) throw UnsupportedTrimException("Not a RIFF WAVE file")
        val chunks = ArrayList<Chunk>()
        var position = RIFF_HEADER
        while (position + CHUNK_HEADER <= limit) {
            val id = data.ascii(position)
            val declared = data.u32le(position + Int.SIZE_BYTES)
            // A streamed or oversized file leaves the data size wrong; the bytes present are what counts.
            val size = declared.coerceAtMost((limit - position - CHUNK_HEADER).toLong()).toInt()
            chunks += Chunk(id, position + CHUNK_HEADER, size)
            position += CHUNK_HEADER + size + size % 2
        }
        return chunks
    }

    private fun header(id: String, size: Long): ByteArray =
        id.toByteArray(Charsets.US_ASCII) + ByteArray(Int.SIZE_BYTES).also { it.putU32le(0, size) }

    private fun SourceBytes.ascii(at: Int): String = String(copyOfRange(at, at + Int.SIZE_BYTES), Charsets.US_ASCII)

    private fun SourceBytes.u16le(at: Int): Int = u8(at) or (u8(at + 1) shl Byte.SIZE_BITS)

    private fun SourceBytes.u32le(at: Int): Long = copyOfRange(at, at + Int.SIZE_BYTES).u32le(0)

    private const val RIFF_HEADER = 12
    private const val RIFF_FORM_TYPE_AT = 8
    private const val RIFF_FORM_TYPE_SIZE = 4L
    private const val CHUNK_HEADER = 8
    private const val SAMPLE_RATE_AT = 4
    private const val BLOCK_ALIGN_AT = 12

    /** PCM, IEEE float and the extensible header, whose sub-format is one of those two in practice. */
    private val SUPPORTED_FORMATS = setOf(1, 3, 0xFFFE)
}
