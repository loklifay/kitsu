package dev.loklifay.kitsu.data.scanner.cue

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** `fLaC`, a STREAMINFO at 44.1 kHz, and the blocks given, the last one flagged as last. No audio. */
internal fun flac(vararg blocks: Pair<Int, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    out.write("fLaC".toByteArray(Charsets.US_ASCII))
    val streamInfo = ByteArray(STREAMINFO_SIZE).also { info ->
        // 44 100 Hz in the 20 bits that start at byte 10.
        info[10] = (44_100 shr 12).toByte()
        info[11] = (44_100 shr 4 and 0xFF).toByte()
        info[12] = (44_100 and 0x0F shl 4).toByte()
    }
    val all = listOf(0 to streamInfo) + blocks
    all.forEachIndexed { index, (type, body) ->
        out.write(if (index == all.lastIndex) type or 0x80 else type)
        out.write(body.size shr 16 and 0xFF)
        out.write(body.size shr 8 and 0xFF)
        out.write(body.size and 0xFF)
        out.write(body)
    }
    return out.toByteArray()
}

/** A FLAC header whose Vorbis comment block holds [comment], e.g. `CUESHEET=…`. */
internal fun flacWithComment(comment: String): ByteArray {
    val vendor = "test".toByteArray()
    val field = comment.toByteArray(Charsets.UTF_8)
    val body = ByteBuffer.allocate(4 + vendor.size + 4 + 4 + field.size).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(vendor.size).put(vendor).putInt(1).putInt(field.size).put(field)
        .array()
    return flac(4 to body)
}

private const val STREAMINFO_SIZE = 34
