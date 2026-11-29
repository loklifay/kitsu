package dev.loklifay.kitsu.util

import android.media.AudioFormat
import android.media.MediaFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The decoder's actual PCM layout: a vendor decoder may answer 24-bit FLAC with floats or packed 24-bit words. */
enum class PcmEncoding(val bytesPerSample: Int) {
    UNSIGNED_8BIT(1),
    SIGNED_16BIT(2),
    PACKED_24BIT(3),
    SIGNED_32BIT(4),
    FLOAT(Float.SIZE_BYTES),
    ;

    fun sampleCount(byteCount: Int): Int = byteCount / bytesPerSample

    /** Sample [index] of a [pcmWindow], full scale at ±1; a float decoder's overs above it are kept. */
    fun sampleAt(window: ByteBuffer, index: Int): Float {
        val at = index * bytesPerSample
        return when (this) {
            UNSIGNED_8BIT -> (window.get(at).toInt() and BYTE_MASK) / SIGNED_8BIT_SCALE - 1f
            SIGNED_16BIT -> window.getShort(at) / SIGNED_16BIT_SCALE
            PACKED_24BIT -> packed24(window, at) / SIGNED_24BIT_SCALE
            SIGNED_32BIT -> window.getInt(at) / SIGNED_32BIT_SCALE
            FLOAT -> window.getFloat(at)
        }
    }

    private fun packed24(window: ByteBuffer, at: Int): Int {
        val low = window.get(at).toInt() and BYTE_MASK
        val mid = window.get(at + 1).toInt() and BYTE_MASK
        // The top byte keeps its sign, which is what makes the whole word signed.
        val high = window.get(at + 2).toInt()
        return (high shl BITS_PER_BYTE * 2) or (mid shl BITS_PER_BYTE) or low
    }

    companion object {
        private const val BYTE_MASK = 0xFF
        private const val BITS_PER_BYTE = 8
        private const val SIGNED_8BIT_SCALE = 128f
        private const val SIGNED_16BIT_SCALE = 32_768f
        private const val SIGNED_24BIT_SCALE = 8_388_608f
        private const val SIGNED_32BIT_SCALE = 2_147_483_648f

        fun of(audioFormatEncoding: Int): PcmEncoding? = when (audioFormatEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> UNSIGNED_8BIT
            AudioFormat.ENCODING_PCM_16BIT -> SIGNED_16BIT
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> PACKED_24BIT
            AudioFormat.ENCODING_PCM_32BIT -> SIGNED_32BIT
            AudioFormat.ENCODING_PCM_FLOAT -> FLOAT
            else -> null
        }
    }
}

/** An absent key or an unreadable encoding falls back to 16-bit. */
fun MediaFormat.pcmEncoding(): PcmEncoding {
    val declared = if (containsKey(MediaFormat.KEY_PCM_ENCODING)) {
        getInteger(MediaFormat.KEY_PCM_ENCODING)
    } else {
        AudioFormat.ENCODING_PCM_16BIT
    }
    return PcmEncoding.of(declared) ?: PcmEncoding.SIGNED_16BIT
}

/** `MediaCodec` hands back a buffer positioned at the valid data, so absolute reads on the original start wrong. */
fun ByteBuffer.pcmWindow(): ByteBuffer = slice().order(ByteOrder.LITTLE_ENDIAN)
