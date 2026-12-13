package dev.loklifay.kitsu.domain.service.trim

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** One coded FLAC frame: where it starts, how long it is, where its header ends and how many samples it holds. */
internal data class FlacFrame(val offset: Int, val size: Int, val headerSize: Int, val blockSize: Int)

internal class FlacLayout(
    /** The metadata blocks after "fLaC", each with its 4-byte header, in file order. */
    val blocks: List<ByteArray>,
    val sampleRate: Int,
    val frames: List<FlacFrame>,
)

/**
 * Cuts a FLAC on frame boundaries. Metadata is copied except the seek table (stale) and STREAMINFO (new sample
 * count, MD5 zeroed as "unknown"); kept frames are renumbered from zero with both CRCs recomputed, or decoders refuse
 * to seek.
 */
internal object FlacCutter : LosslessCutter {

    override fun cut(source: File, target: File, plan: TrimPlan) {
        RandomAccessFile(source, "r").use { file ->
            val data = file.channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length())
            val layout = parse(data)
            val kept = layout.frames.keptBy(plan, { it.blockSize }, { layout.sampleRate })
            if (kept.isEmpty()) throw NothingLeftToKeepException()

            target.outputStream().buffered().use { out ->
                out.write(MARKER.toByteArray(Charsets.US_ASCII))
                writeMetadata(out, layout.blocks, kept.sumOf { it.blockSize.toLong() })
                var sampleNumber = 0L
                kept.forEachIndexed { index, frame ->
                    out.write(renumbered(data, frame, index.toLong(), sampleNumber))
                    sampleNumber += frame.blockSize
                }
            }
        }
    }

    fun parse(data: ByteBuffer): FlacLayout {
        val limit = data.limit()
        val marked = limit >= MIN_STREAM && (MARKER.indices).all { data.get(it) == MARKER[it].code.toByte() }
        if (!marked) throw UnsupportedTrimException("Not a FLAC stream")
        val (blocks, audioStart) = metadataBlocks(data)
        val streamInfo = blocks.firstOrNull { it[0].toInt() and BLOCK_TYPE_MASK == STREAMINFO }
        val sampleRate = streamInfo?.let { it.u24(BLOCK_HEADER + STREAMINFO_RATE_AT) shr STREAMINFO_RATE_SHIFT } ?: 0
        if (sampleRate == 0) throw UnsupportedTrimException("No STREAMINFO")
        return FlacLayout(blocks, sampleRate, frames(data, audioStart))
    }

    /** Every metadata block with its header, and where the first frame starts. */
    private fun metadataBlocks(data: ByteBuffer): Pair<List<ByteArray>, Int> {
        val blocks = ArrayList<ByteArray>()
        var position = MARKER.length
        var last = false
        while (!last && position + BLOCK_HEADER <= data.limit()) {
            val header = data.get(position).toInt() and BYTE_MASK
            val block = ByteArray(BLOCK_HEADER + data.u24(position + 1)).also { data.copyTo(position, it) }
            blocks += block
            position += block.size
            last = header and LAST_BLOCK_FLAG != 0
        }
        if (!last) throw UnsupportedTrimException("Metadata runs past the end")
        return blocks to position
    }

    /** Every frame up to the end of the file. A damaged frame hides all after it, so the file is refused. */
    private fun frames(data: ByteBuffer, from: Int): List<FlacFrame> {
        val frames = ArrayList<FlacFrame>()
        var next = frameAt(data, from)
        while (next != null) {
            frames += next
            next = frameAt(data, next.offset + next.size)
        }
        val end = frames.lastOrNull()?.let { it.offset + it.size } ?: throw UnsupportedTrimException("No FLAC frames")
        if (end != data.limit() && !endsInId3v1(data, end)) {
            throw UnsupportedTrimException("Unreadable FLAC frame at byte $end of ${data.limit()}")
        }
        return frames
    }

    private fun frameAt(data: ByteBuffer, start: Int): FlacFrame? {
        if (start >= data.limit()) return null
        val header = headerAt(data, start) ?: return null
        val end = frameEnd(data, start, header.first) ?: return null
        return FlacFrame(start, end - start, header.first, header.second)
    }

    /**
     * The next valid frame header preceded by the CRC-16 of everything since [start], or the end of the stream.
     * Zero padding after a frame keeps its CRC at 0, so the frame ends before it.
     */
    private fun frameEnd(data: ByteBuffer, start: Int, headerSize: Int): Int? {
        val limit = data.limit()
        var crc = 0
        var index = start
        var zerosFrom: Int? = null
        // The CRC runs two bytes behind the scan: at a candidate boundary it covers the frame minus its footer.
        while (index + 2 <= limit) {
            val candidate = index + 2
            val byte = data.get(index).toInt() and BYTE_MASK
            if (byte != 0 && zerosFrom != null && index >= zerosFrom) zerosFrom = null
            if (candidate - start > headerSize + 2 && crc == data.u16(index)) {
                // A footer ending in 0 also matches one byte early, so only zeros over the whole footer are padding.
                if (isBoundary(data, candidate)) return zerosFrom?.takeIf { it <= index } ?: candidate
                zerosFrom = zerosFrom ?: candidate
            }
            crc = FlacCodec.crc16Step(crc, byte)
            index++
        }
        return null
    }

    private fun isBoundary(data: ByteBuffer, at: Int): Boolean =
        at == data.limit() || endsInId3v1(data, at) || headerAt(data, at) != null

    /** Some taggers append an ID3v1 block to FLAC too; it is not a frame and is dropped. */
    private fun endsInId3v1(data: ByteBuffer, at: Int): Boolean =
        at == data.limit() - ID3V1_SIZE && "TAG".indices.all { data.get(at + it) == "TAG"[it].code.toByte() }

    /** The header at [at] as (size, block size), or null when the bytes there are not a valid one. */
    @Suppress("MagicNumber", "ReturnCount") // FLAC frame header fields
    private fun headerAt(data: ByteBuffer, at: Int): Pair<Int, Int>? {
        val limit = data.limit()
        if (at + 6 > limit) return null
        if (data.get(at).toInt() and 0xFF != 0xFF || data.get(at + 1).toInt() and 0xFE != 0xF8) return null
        val blockCode = data.get(at + 2).toInt() and 0xFF shr 4
        val rateCode = data.get(at + 2).toInt() and 0x0F
        if (blockCode == 0 || rateCode == 15) return null
        val channelCode = data.get(at + 3).toInt() and 0xFF shr 4
        if (channelCode > 10 || data.get(at + 3).toInt() and 1 != 0) return null
        val numberEnd = at + 4 + (FlacCodec.utf8Length(data.get(at + 4).toInt() and 0xFF) ?: return null)
        val blockSize = blockSizeOf(blockCode, data, numberEnd) ?: return null
        val crcAt = numberEnd + extraBlockSizeBytes(blockCode) + extraRateBytes(rateCode)
        if (crcAt >= limit) return null
        var crc = 0
        for (index in at until crcAt) crc = FlacCodec.crc8Step(crc, data.get(index).toInt() and BYTE_MASK)
        if (crc != (data.get(crcAt).toInt() and BYTE_MASK)) return null
        return (crcAt + 1 - at) to blockSize
    }

    @Suppress("MagicNumber") // the block size codes of the FLAC frame header
    private fun blockSizeOf(code: Int, data: ByteBuffer, extraAt: Int): Int? = when (code) {
        1 -> 192
        in 2..5 -> 576 shl (code - 2)
        6 -> data.getOrNull(extraAt)?.plus(1)
        7 -> data.u16OrNull(extraAt)?.plus(1)
        else -> 256 shl (code - 8)
    }

    @Suppress("MagicNumber")
    private fun extraBlockSizeBytes(code: Int): Int = when (code) {
        6 -> 1
        7 -> 2
        else -> 0
    }

    @Suppress("MagicNumber")
    private fun extraRateBytes(code: Int): Int = when (code) {
        12 -> 1
        13, 14 -> 2
        else -> 0
    }

    /** The frame with its number replaced and both checksums recomputed. */
    @Suppress("MagicNumber")
    private fun renumbered(data: ByteBuffer, frame: FlacFrame, frameIndex: Long, sampleNumber: Long): ByteArray {
        val variable = data.get(frame.offset + 1).toInt() and 1 == 1
        val oldNumberLength = FlacCodec.utf8Length(data.get(frame.offset + 4).toInt() and 0xFF) ?: 1
        val out = ByteArrayOutputStream(frame.size + 8)
        for (index in 0 until 4) out.write(data.get(frame.offset + index).toInt())
        out.write(FlacCodec.utf8Number(if (variable) sampleNumber else frameIndex))
        // Block size and sample rate extras sit between the number and the CRC-8.
        for (index in frame.offset + 4 + oldNumberLength until frame.offset + frame.headerSize - 1) {
            out.write(data.get(index).toInt())
        }
        val header = out.toByteArray()
        var crc8 = 0
        header.forEach { crc8 = FlacCodec.crc8Step(crc8, it.toInt() and BYTE_MASK) }
        out.write(crc8)
        for (index in frame.offset + frame.headerSize until frame.offset + frame.size - 2) {
            out.write(data.get(index).toInt())
        }
        val body = out.toByteArray()
        var crc16 = 0
        body.forEach { crc16 = FlacCodec.crc16Step(crc16, it.toInt() and BYTE_MASK) }
        out.write(crc16 shr 8)
        out.write(crc16 and BYTE_MASK)
        return out.toByteArray()
    }

    @Suppress("MagicNumber") // STREAMINFO bit layout
    private fun writeMetadata(out: OutputStream, blocks: List<ByteArray>, totalSamples: Long) {
        val kept = blocks.filter { it[0].toInt() and BLOCK_TYPE_MASK != SEEKTABLE }.map { it.copyOf() }
        kept.forEachIndexed { index, block ->
            val type = block[0].toInt() and BLOCK_TYPE_MASK
            block[0] = (type or if (index == kept.lastIndex) LAST_BLOCK_FLAG else 0).toByte()
            if (type == STREAMINFO) {
                // Bytes 13..17 of the block data end in the 36-bit sample count.
                val at = 4 + 13
                val highBits = (totalSamples ushr 32).toInt() and 0x0F
                block[at] = ((block[at].toInt() and 0xF0) or highBits).toByte()
                block.putU32(at + 1, totalSamples and 0xFFFFFFFFL)
                block.fill(0, 4 + 18, 4 + 34)
            }
            out.write(block)
        }
    }

    private fun ByteBuffer.copyTo(at: Int, target: ByteArray) {
        for (index in target.indices) target[index] = get(at + index)
    }

    @Suppress("MagicNumber")
    private fun ByteBuffer.u16(at: Int): Int =
        (get(at).toInt() and BYTE_MASK shl 8) or (get(at + 1).toInt() and BYTE_MASK)

    private fun ByteBuffer.u16OrNull(at: Int): Int? = if (at + 2 <= limit()) u16(at) else null

    private fun ByteBuffer.getOrNull(at: Int): Int? = if (at < limit()) get(at).toInt() and BYTE_MASK else null

    @Suppress("MagicNumber")
    private fun ByteBuffer.u24(at: Int): Int = (u16(at) shl 8) or (get(at + 2).toInt() and BYTE_MASK)

    private const val MARKER = "fLaC"
    private const val MIN_STREAM = 8
    private const val BLOCK_HEADER = 4
    private const val BLOCK_TYPE_MASK = 0x7F
    private const val LAST_BLOCK_FLAG = 0x80
    private const val STREAMINFO = 0
    private const val STREAMINFO_RATE_AT = 10
    private const val STREAMINFO_RATE_SHIFT = 4
    private const val SEEKTABLE = 3
    private const val ID3V1_SIZE = 128
    private const val BYTE_MASK = 0xFF
}
