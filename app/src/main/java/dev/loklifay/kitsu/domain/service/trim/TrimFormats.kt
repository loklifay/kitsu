package dev.loklifay.kitsu.domain.service.trim

import android.media.MediaMuxer
import dev.loklifay.kitsu.domain.service.tags.id3v2Size
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** A cutter that copies coded frames as they are, so the kept audio is bit for bit the source's. */
internal fun interface LosslessCutter {
    fun cut(source: File, target: File, plan: TrimPlan)
}

/** The source is not what its extension promised, or uses a variant the cutter does not handle. */
class UnsupportedTrimException(message: String) : Exception(message)

/** The plan keeps no whole frame of the source. */
class NothingLeftToKeepException : Exception("Nothing left to keep")

@Suppress("MagicNumber") // big-endian byte assembly
internal fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

@Suppress("MagicNumber")
internal fun ByteArray.u16(at: Int): Int = (u8(at) shl 8) or u8(at + 1)

@Suppress("MagicNumber")
internal fun ByteArray.u24(at: Int): Int = (u8(at) shl 16) or (u8(at + 1) shl 8) or u8(at + 2)

@Suppress("MagicNumber")
internal fun ByteArray.u32(at: Int): Long = (u16(at).toLong() shl 16) or u16(at + 2).toLong()

@Suppress("MagicNumber")
internal fun ByteArray.putU32(at: Int, value: Long) {
    this[at] = (value ushr 24).toByte()
    this[at + 1] = (value ushr 16).toByte()
    this[at + 2] = (value ushr 8).toByte()
    this[at + 3] = value.toByte()
}

@Suppress("MagicNumber")
internal fun ByteArray.u32le(at: Int): Long =
    (u8(at).toLong()) or (u8(at + 1).toLong() shl 8) or (u8(at + 2).toLong() shl 16) or (u8(at + 3).toLong() shl 24)

@Suppress("MagicNumber")
internal fun ByteArray.putU32le(at: Int, value: Long) {
    this[at] = value.toByte()
    this[at + 1] = (value ushr 8).toByte()
    this[at + 2] = (value ushr 16).toByte()
    this[at + 3] = (value ushr 24).toByte()
}

internal fun ByteArray.startsWith(ascii: String, at: Int = 0): Boolean =
    at + ascii.length <= size && ascii.indices.all { this[at + it] == ascii[it].code.toByte() }

/** A source file mapped read-only, with the reads the frame cutters need: a two-hour mix never lands on the heap. */
internal class SourceBytes(private val buffer: ByteBuffer) {
    val size: Int get() = buffer.limit()

    @Suppress("MagicNumber")
    fun u8(at: Int): Int = buffer.get(at).toInt() and 0xFF

    fun startsWith(ascii: String, at: Int = 0): Boolean =
        at + ascii.length <= size && ascii.indices.all { buffer.get(at + it) == ascii[it].code.toByte() }

    fun copyOfRange(from: Int, to: Int): ByteArray =
        ByteArray(to - from).also { buffer.duplicate().apply { position(from) }.get(it) }

    fun writeTo(out: OutputStream, offset: Int, length: Int) {
        var position = offset
        val end = offset + length
        while (position < end) {
            val next = minOf(end, position + COPY_CHUNK)
            out.write(copyOfRange(position, next))
            position = next
        }
    }

    /** Size of an ID3v2 tag at the very start, header and footer included; 0 when there is none. */
    fun id3v2Size(): Int = id3v2Size(size, ::u8).coerceAtMost(size)

    companion object {
        private const val COPY_CHUNK = 64 * 1024

        fun of(bytes: ByteArray) = SourceBytes(ByteBuffer.wrap(bytes))

        fun <T> mapped(file: File, block: (SourceBytes) -> T): T = RandomAccessFile(file, "r").use {
            block(SourceBytes(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())))
        }
    }
}

/**
 * Frames whose middle falls inside a kept span, so a cut lands on the nearest frame boundary.
 * Time comes from sample totals, as rounding each frame accumulates drift.
 */
internal fun <T> List<T>.keptBy(plan: TrimPlan, samples: (T) -> Int, sampleRate: (T) -> Int): List<T> {
    val kept = ArrayList<T>(size)
    val samplesByRate = HashMap<Int, Long>()
    var spanIndex = 0
    for (frame in this) {
        val rate = sampleRate(frame)
        val startUs = samplesByRate.entries.sumOf { (at, count) -> count * MICROS_PER_SECOND / at }
        val middle = startUs + samples(frame) * MICROS_PER_SECOND / 2 / rate
        samplesByRate.merge(rate, samples(frame).toLong(), Long::plus)
        while (spanIndex < plan.spans.size && plan.spans[spanIndex].endUs <= middle) spanIndex++
        if (spanIndex == plan.spans.size) break
        if (middle >= plan.spans[spanIndex].startUs) kept += frame
    }
    return kept
}

internal const val MICROS_PER_SECOND = 1_000_000L

/** A muxer released while still started throws on its own; that must not replace the failure that got here. */
internal fun MediaMuxer.releaseQuietly() {
    try {
        release()
    } catch (e: IllegalStateException) {
        KitsuLog.i("TrimFormats", "Muxer released mid-write: ${e.message}")
    }
}
