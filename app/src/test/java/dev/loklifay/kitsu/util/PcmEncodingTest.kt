package dev.loklifay.kitsu.util

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A decoder may answer in floats or packed 24-bit words, which 16-bit reads turn into nonsense. Full
 * scale reads as ±1 in every layout, and the window starts where `MediaCodec` positioned the buffer.
 */
class PcmEncodingTest {

    @Test
    fun `sixteen bit full scale reads as plus and minus one`() {
        val window = littleEndian(2 * Short.SIZE_BYTES) { it.putShort(Short.MIN_VALUE).putShort(Short.MAX_VALUE) }

        assertEquals(-1f, PcmEncoding.SIGNED_16BIT.sampleAt(window, 0))
        assertEquals(1f, PcmEncoding.SIGNED_16BIT.sampleAt(window, 1), NEAR_FULL_SCALE)
    }

    @Test
    fun `float samples pass through with their overs kept`() {
        val window = littleEndian(3 * Float.SIZE_BYTES) { it.putFloat(-0.5f).putFloat(0.25f).putFloat(4f) }

        assertEquals(-0.5f, PcmEncoding.FLOAT.sampleAt(window, 0))
        assertEquals(0.25f, PcmEncoding.FLOAT.sampleAt(window, 1))
        // A true-peak measurement needs the over; the AAC transcoder clamps on its own.
        assertEquals(4f, PcmEncoding.FLOAT.sampleAt(window, 2))
    }

    @Test
    fun `packed twenty-four bit keeps its sign`() {
        // 0x800000 is the most negative 24-bit word, 0x7FFFFF the most positive; little-endian.
        val window = littleEndian(2 * PACKED_24_BYTES) { buffer ->
            buffer.put(0).put(0).put(0x80.toByte())
            buffer.put(0xFF.toByte()).put(0xFF.toByte()).put(0x7F)
        }

        assertEquals(-1f, PcmEncoding.PACKED_24BIT.sampleAt(window, 0))
        assertEquals(1f, PcmEncoding.PACKED_24BIT.sampleAt(window, 1), NEAR_FULL_SCALE)
    }

    @Test
    fun `eight bit is unsigned around the midpoint`() {
        val window = littleEndian(3) { it.put(0).put(0x80.toByte()).put(0xFF.toByte()) }

        assertEquals(-1f, PcmEncoding.UNSIGNED_8BIT.sampleAt(window, 0))
        assertEquals(0f, PcmEncoding.UNSIGNED_8BIT.sampleAt(window, 1))
        assertEquals(1f, PcmEncoding.UNSIGNED_8BIT.sampleAt(window, 2), EIGHT_BIT_STEP)
    }

    @Test
    fun `thirty-two bit full scale reads as plus and minus one`() {
        val window = littleEndian(2 * Int.SIZE_BYTES) { it.putInt(Int.MIN_VALUE).putInt(Int.MAX_VALUE) }

        assertEquals(-1f, PcmEncoding.SIGNED_32BIT.sampleAt(window, 0))
        assertEquals(1f, PcmEncoding.SIGNED_32BIT.sampleAt(window, 1), NEAR_FULL_SCALE)
    }

    @Test
    fun `the window starts where the codec positioned the buffer`() {
        val buffer = ByteBuffer.allocate(3 * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putShort(0).putShort(Short.MAX_VALUE).putShort(0)
        buffer.position(Short.SIZE_BYTES)

        val window = buffer.pcmWindow()

        assertEquals(1f, PcmEncoding.SIGNED_16BIT.sampleAt(window, 0), NEAR_FULL_SCALE)
    }

    @Test
    fun `sample count follows the width of the encoding`() {
        assertEquals(6, PcmEncoding.SIGNED_16BIT.sampleCount(12))
        assertEquals(4, PcmEncoding.PACKED_24BIT.sampleCount(12))
        assertEquals(3, PcmEncoding.FLOAT.sampleCount(12))
    }

    private fun littleEndian(size: Int, fill: (ByteBuffer) -> Unit): ByteBuffer {
        val buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        fill(buffer)
        buffer.rewind()
        return buffer.pcmWindow()
    }

    private companion object {
        /** Signed PCM is asymmetric: the positive peak is one step short of full scale. */
        const val NEAR_FULL_SCALE = 1e-4f
        const val EIGHT_BIT_STEP = 1f / 128f
        const val PACKED_24_BYTES = 3
    }
}
