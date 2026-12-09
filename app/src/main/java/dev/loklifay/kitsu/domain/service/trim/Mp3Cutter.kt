package dev.loklifay.kitsu.domain.service.trim

import java.io.File

/** One MPEG audio frame of a source file. */
internal data class MpegFrame(val offset: Int, val size: Int, val samples: Int, val sampleRate: Int)

/** What sits where in an MP3 file: the leading tag, the frames, and whatever trails them. */
internal class Mp3Layout(
    val headerEnd: Int,
    /** The Xing/Info frame, which describes the stream rather than carrying audio. */
    val infoFrame: MpegFrame?,
    val frames: List<MpegFrame>,
    val trailerStart: Int,
)

/**
 * Cuts an MP3 on frame boundaries; tags are copied verbatim and a Xing/Info frame is rewritten, or a VBR file reports
 * the wrong length. A frame after a cut may borrow from a gone frame (bit reservoir): a few ms of noise at worst.
 */
internal object Mp3Cutter : LosslessCutter {

    override fun cut(source: File, target: File, plan: TrimPlan) = SourceBytes.mapped(source) { bytes ->
        val layout = parse(bytes)
        val starts = LongArray(layout.frames.size)
        val durations = LongArray(layout.frames.size)
        var clock = 0L
        layout.frames.forEachIndexed { index, frame ->
            starts[index] = clock
            durations[index] = frame.samples * MICROS_PER_SECOND / frame.sampleRate
            clock += durations[index]
        }
        val kept = keptFrames(starts, durations, plan).map { layout.frames[it] }
        if (kept.isEmpty()) throw NothingLeftToKeepException()

        target.outputStream().buffered().use { out ->
            bytes.writeTo(out, 0, layout.headerEnd)
            layout.infoFrame?.let { out.write(rewrittenInfoFrame(bytes, it, kept)) }
            kept.forEach { bytes.writeTo(out, it.offset, it.size) }
            bytes.writeTo(out, layout.trailerStart, bytes.size - layout.trailerStart)
        }
    }

    fun parse(bytes: ByteArray): Mp3Layout = parse(SourceBytes.of(bytes))

    fun parse(bytes: SourceBytes): Mp3Layout {
        val headerEnd = bytes.id3v2Size()
        var position: Int? = resync(bytes, headerEnd) ?: throw UnsupportedTrimException("No MPEG audio frames")
        val frames = ArrayList<MpegFrame>()
        var infoFrame: MpegFrame? = null
        var trailerStart = bytes.size
        while (position != null && position < bytes.size) {
            val frame = frameAt(bytes, position)?.takeIf { it.offset + it.size <= bytes.size }
            when {
                frame == null -> {
                    // Junk inside the stream is dropped; anything else past the last frame is a trailing tag.
                    val next = if (looksLikeTrailingTag(bytes, position)) null else resync(bytes, position + 1)
                    if (next == null) trailerStart = position
                    position = next
                }

                frames.isEmpty() && infoFrame == null && infoTagOffset(bytes, frame) != null -> {
                    infoFrame = frame
                    position += frame.size
                }

                else -> {
                    frames += frame
                    position += frame.size
                }
            }
        }
        return Mp3Layout(headerEnd, infoFrame, frames, trailerStart)
    }

    /** The first offset from [from] where two consecutive frames agree: one alone may be a false sync. */
    private fun resync(bytes: SourceBytes, from: Int): Int? = (from..bytes.size - HEADER_SIZE).firstOrNull { position ->
        val frame = frameAt(bytes, position) ?: return@firstOrNull false
        val next = frame.offset + frame.size
        next == bytes.size || frameAt(bytes, next)?.sampleRate == frame.sampleRate
    }

    private fun looksLikeTrailingTag(bytes: SourceBytes, at: Int): Boolean =
        bytes.startsWith("TAG", at) || bytes.startsWith("APETAGEX", at) || bytes.startsWith("LYRICS", at)

    fun frameAt(bytes: SourceBytes, at: Int): MpegFrame? {
        if (at + HEADER_SIZE > bytes.size) return null
        val header = MpegHeader.of(bytes.u8(at), bytes.u8(at + 1), bytes.u8(at + 2)) ?: return null
        return MpegFrame(at, header.frameSize, header.samples, header.sampleRate)
    }

    /** Where "Xing" or "Info" starts inside [frame], after the side information. */
    @Suppress("MagicNumber") // side-information sizes by version and channel mode
    private fun infoTagOffset(bytes: SourceBytes, frame: MpegFrame): Int? {
        val mpeg1 = bytes.u8(frame.offset + 1) shr 3 and 3 == 3
        val mono = bytes.u8(frame.offset + 3) shr 6 == 3
        val sideInfo = when {
            mpeg1 && mono -> 17
            mpeg1 -> 32
            mono -> 9
            else -> 17
        }
        val at = frame.offset + HEADER_SIZE + sideInfo
        return at.takeIf { bytes.startsWith("Xing", it) || bytes.startsWith("Info", it) }
    }

    /** The info frame with the kept stream's frame count, byte count and seek table. */
    @Suppress("MagicNumber") // Xing header layout: flags, then each field its flag announces
    private fun rewrittenInfoFrame(bytes: SourceBytes, info: MpegFrame, kept: List<MpegFrame>): ByteArray {
        val frame = bytes.copyOfRange(info.offset, info.offset + info.size)
        val tagAt = requireNotNull(infoTagOffset(bytes, info)) - info.offset
        val flags = frame.u32(tagAt + 4).toInt()
        val totalBytes = info.size.toLong() + kept.sumOf { it.size.toLong() }
        var field = tagAt + 8
        if (flags and XING_FRAMES != 0) {
            frame.putU32(field, kept.size.toLong())
            field += 4
        }
        if (flags and XING_BYTES != 0) {
            frame.putU32(field, totalBytes)
            field += 4
        }
        if (flags and XING_TOC != 0 && field + TOC_SIZE <= frame.size) {
            seekTable(info.size.toLong(), kept, totalBytes).copyInto(frame, field)
        }
        return frame
    }

    /** Entry i: how far into the file, in 256ths, the audio at i % of the duration begins. */
    private fun seekTable(leadBytes: Long, kept: List<MpegFrame>, totalBytes: Long): ByteArray {
        val offsets = LongArray(kept.size)
        var position = leadBytes
        kept.forEachIndexed { index, frame ->
            offsets[index] = position
            position += frame.size
        }
        return ByteArray(TOC_SIZE) { percent ->
            val frameIndex = (percent * kept.size / TOC_SIZE).coerceAtMost(kept.size - 1)
            (offsets[frameIndex] * TOC_SCALE / totalBytes).coerceIn(0, TOC_SCALE - 1).toByte()
        }
    }

    private const val HEADER_SIZE = 4
    private const val XING_FRAMES = 1
    private const val XING_BYTES = 2
    private const val XING_TOC = 4
    private const val TOC_SIZE = 100
    private const val TOC_SCALE = 256L
}

/** The three bytes of an MPEG audio frame header that decide its length, decoded. */
internal class MpegHeader private constructor(val frameSize: Int, val samples: Int, val sampleRate: Int) {

    @Suppress("MagicNumber") // MPEG audio header fields and their tables
    companion object {
        private const val VERSION_1 = 3
        private const val VERSION_RESERVED = 1
        private const val LAYER_1 = 3
        private const val LAYER_3 = 1
        private const val LAYER_RESERVED = 0

        private val SAMPLE_RATES = intArrayOf(44_100, 48_000, 32_000)
        private val V1_L1 = intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448)
        private val V1_L2 = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384)
        private val V1_L3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        private val V2_L1 = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256)
        private val V2_L23 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)

        fun of(first: Int, second: Int, third: Int): MpegHeader? {
            if (first != 0xFF || second and 0xE0 != 0xE0) return null
            val version = second shr 3 and 3
            val layer = second shr 1 and 3
            val bitrateIndex = third shr 4
            val rateIndex = third shr 2 and 3
            if (version == VERSION_RESERVED || layer == LAYER_RESERVED || rateIndex == 3) return null
            if (bitrateIndex == 0 || bitrateIndex == 15) return null
            val mpeg1 = version == VERSION_1
            val bitrate = bitrateTable(mpeg1, layer)[bitrateIndex] * 1000
            // MPEG-2 halves the MPEG-1 rates and MPEG-2.5 halves them again.
            val sampleRate = SAMPLE_RATES[rateIndex] shr (VERSION_1 - version).coerceAtMost(2)
            return framed(layer, lowSampling = layer == LAYER_3 && !mpeg1, bitrate, sampleRate, third shr 1 and 1)
        }

        /** Layer I counts in 4-byte slots of 384 samples; MPEG-2 layer III frames hold half the samples. */
        private fun framed(layer: Int, lowSampling: Boolean, bitrate: Int, sampleRate: Int, padding: Int) = when {
            layer == LAYER_1 -> MpegHeader((12 * bitrate / sampleRate + padding) * 4, 384, sampleRate)
            lowSampling -> MpegHeader(72 * bitrate / sampleRate + padding, 576, sampleRate)
            else -> MpegHeader(144 * bitrate / sampleRate + padding, 1152, sampleRate)
        }

        private fun bitrateTable(mpeg1: Boolean, layer: Int): IntArray = when {
            mpeg1 && layer == LAYER_1 -> V1_L1
            mpeg1 && layer == LAYER_3 -> V1_L3
            mpeg1 -> V1_L2
            layer == LAYER_1 -> V2_L1
            else -> V2_L23
        }
    }
}
