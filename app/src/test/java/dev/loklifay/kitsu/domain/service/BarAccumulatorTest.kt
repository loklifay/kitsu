package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.util.PcmEncoding
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Test

/** The run-based fold must put every sample in the bar the per-sample rule would, across buffer edges. */
class BarAccumulatorTest {

    private fun pcm16(samples: ShortArray): ByteBuffer =
        ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            samples.forEach(::putShort)
            flip()
        }

    /** The rule the fold replaces: sample `i` belongs to bar `i / samplesPerBar`, the overflow to the last. */
    private fun perSample(samples: ShortArray, barCount: Int, samplesPerBar: Long): FloatArray {
        val sums = DoubleArray(barCount)
        val counts = IntArray(barCount)
        samples.forEachIndexed { i, raw ->
            val bar = (i / samplesPerBar).toInt().coerceAtMost(barCount - 1)
            val sample = raw / 32_768f
            sums[bar] += (sample * sample).toDouble()
            counts[bar]++
        }
        val peaks = FloatArray(barCount) { if (counts[it] > 0) sqrt(sums[it] / counts[it]).toFloat() else 0f }
        val max = peaks.max()
        return FloatArray(barCount) { if (max > 0f) peaks[it] / max else 0f }
    }

    @Test
    fun `buffers split across bars land where the per-sample rule puts them`() {
        val samples = ShortArray(103) { ((it * 977) % 30_000 - 15_000).toShort() }
        val accumulator = BarAccumulator(barCount = 4)

        var processed = 0L
        for (chunk in samples.toList().chunked(7)) {
            val buffer = pcm16(chunk.toShortArray())
            processed += accumulator.add(buffer, buffer.remaining(), PcmEncoding.SIGNED_16BIT, processed, 20)
        }

        assertArrayEquals(perSample(samples, 4, 20), accumulator.normalised(), 1e-5f)
    }
}
