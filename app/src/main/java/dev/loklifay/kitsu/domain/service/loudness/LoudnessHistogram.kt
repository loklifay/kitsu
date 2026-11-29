package dev.loklifay.kitsu.domain.service.loudness

import java.io.ByteArrayOutputStream
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * Block loudnesses in 0.1 LU bins above R128's absolute gate, as libebur128's histogram mode keeps them;
 * stored so albums merge their tracks' blocks without decoding again.
 */
class LoudnessHistogram private constructor(private val counts: IntArray) {

    constructor() : this(IntArray(BIN_COUNT))

    val blockCount: Int get() = counts.sum()

    /** One block, by its weighted mean square; a block under the absolute gate is dropped here. */
    fun add(energy: Double) {
        val loudness = loudnessOf(energy)
        if (loudness.isNaN() || loudness < ABSOLUTE_GATE_LUFS) return
        counts[binOf(loudness)]++
    }

    operator fun plus(other: LoudnessHistogram): LoudnessHistogram =
        LoudnessHistogram(IntArray(BIN_COUNT) { counts[it] + other.counts[it] })

    /** Integrated loudness: the mean of the blocks within 10 LU of the ungated mean; null with none. */
    fun integratedLufs(): Double? {
        val ungated = meanEnergy(fromBin = 0) ?: return null
        val relativeGate = loudnessOf(ungated) + RELATIVE_GATE_LU
        val fromBin = if (relativeGate < ABSOLUTE_GATE_LUFS) 0 else binOf(relativeGate)
        return meanEnergy(fromBin)?.let(::loudnessOf)
    }

    private fun meanEnergy(fromBin: Int): Double? {
        var blocks = 0L
        var energy = 0.0
        for (bin in fromBin until BIN_COUNT) {
            val count = counts[bin]
            if (count == 0) continue
            blocks += count
            energy += count * BIN_ENERGIES[bin]
        }
        return if (blocks == 0L) null else energy / blocks
    }

    /** The first used bin, the number of bins up to the last used one, then each count; all varints. */
    fun encode(): ByteArray {
        val first = counts.indexOfFirst { it > 0 }
        val output = ByteArrayOutputStream()
        if (first < 0) return output.toByteArray()
        val last = counts.indexOfLast { it > 0 }
        output.writeVarint(first)
        output.writeVarint(last - first + 1)
        for (bin in first..last) output.writeVarint(counts[bin])
        return output.toByteArray()
    }

    companion object {
        const val ABSOLUTE_GATE_LUFS = -70.0
        private const val RELATIVE_GATE_LU = -10.0
        private const val BINS_PER_LU = 10
        private const val TOP_LUFS = 10.0
        private val BIN_COUNT = ((TOP_LUFS - ABSOLUTE_GATE_LUFS) * BINS_PER_LU).toInt()

        /** BS.1770's −0.691 dB offsets the K-weighting's gain at 1 kHz. */
        private const val K_WEIGHTING_OFFSET = -0.691
        private const val DB_PER_DECADE = 10.0

        private val BIN_ENERGIES = DoubleArray(BIN_COUNT) { bin ->
            val centre = ABSOLUTE_GATE_LUFS + (bin + 0.5) / BINS_PER_LU
            10.0.pow((centre - K_WEIGHTING_OFFSET) / DB_PER_DECADE)
        }

        fun loudnessOf(energy: Double): Double = K_WEIGHTING_OFFSET + DB_PER_DECADE * log10(energy)

        private fun binOf(loudness: Double): Int =
            floor((loudness - ABSOLUTE_GATE_LUFS) * BINS_PER_LU).toInt().coerceIn(0, BIN_COUNT - 1)

        /** Null for bytes that are not an encoded histogram. */
        fun decode(bytes: ByteArray): LoudnessHistogram? {
            if (bytes.isEmpty()) return LoudnessHistogram()
            val input = VarintReader(bytes)
            val first = input.next() ?: -1
            val size = input.next() ?: 0
            if (first < 0 || size <= 0 || first + size > BIN_COUNT) return null
            val counts = IntArray(BIN_COUNT)
            for (bin in first until first + size) counts[bin] = input.next() ?: return null
            return LoudnessHistogram(counts).takeIf { input.atEnd }
        }
    }
}

private const val VARINT_PAYLOAD_BITS = 7
private const val VARINT_PAYLOAD = 0x7F
private const val VARINT_MORE = 0x80
private const val VARINT_MAX_SHIFT = 28

private fun ByteArrayOutputStream.writeVarint(value: Int) {
    var rest = value
    while (rest and VARINT_PAYLOAD.inv() != 0) {
        write(rest and VARINT_PAYLOAD or VARINT_MORE)
        rest = rest ushr VARINT_PAYLOAD_BITS
    }
    write(rest)
}

private class VarintReader(private val bytes: ByteArray) {
    private var position = 0

    val atEnd: Boolean get() = position == bytes.size

    fun next(): Int? {
        var value = 0
        var shift = 0
        while (position < bytes.size && shift <= VARINT_MAX_SHIFT) {
            val byte = bytes[position++].toInt()
            value = value or (byte and VARINT_PAYLOAD shl shift)
            if (byte and VARINT_MORE == 0) return value
            shift += VARINT_PAYLOAD_BITS
        }
        return null
    }
}
