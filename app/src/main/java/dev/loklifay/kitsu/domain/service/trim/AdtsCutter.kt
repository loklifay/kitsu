package dev.loklifay.kitsu.domain.service.trim

import java.io.File

/** One ADTS frame: its bytes and the PCM samples it decodes to. */
internal data class AdtsFrame(val offset: Int, val size: Int, val samples: Int, val sampleRate: Int)

/**
 * Cuts a raw AAC (ADTS) stream on frame boundaries, 1024 samples each. A leading ID3v2 tag and
 * anything trailing the last frame are copied as they are.
 */
internal object AdtsCutter : LosslessCutter {

    override fun cut(source: File, target: File, plan: TrimPlan) = SourceBytes.mapped(source) { bytes ->
        val headerEnd = bytes.id3v2Size()
        val frames = ArrayList<AdtsFrame>()
        var position = headerEnd
        while (true) {
            val frame = frameAt(bytes, position) ?: break
            frames += frame
            position += frame.size
        }
        if (frames.isEmpty()) throw UnsupportedTrimException("No ADTS frames")
        val starts = LongArray(frames.size)
        val durations = LongArray(frames.size)
        var clock = 0L
        frames.forEachIndexed { index, frame ->
            starts[index] = clock
            durations[index] = frame.samples * MICROS_PER_SECOND / frame.sampleRate
            clock += durations[index]
        }
        val kept = keptFrames(starts, durations, plan).map { frames[it] }
        if (kept.isEmpty()) throw NothingLeftToKeepException()

        target.outputStream().buffered().use { out ->
            bytes.writeTo(out, 0, headerEnd)
            kept.forEach { bytes.writeTo(out, it.offset, it.size) }
            bytes.writeTo(out, position, bytes.size - position)
        }
    }

    fun frameAt(bytes: ByteArray, at: Int): AdtsFrame? = frameAt(SourceBytes.of(bytes), at)

    @Suppress("MagicNumber", "ReturnCount") // ADTS header fields
    fun frameAt(bytes: SourceBytes, at: Int): AdtsFrame? {
        if (at + 7 > bytes.size) return null
        if (bytes.u8(at) != 0xFF || bytes.u8(at + 1) and 0xF6 != 0xF0) return null
        val rateIndex = bytes.u8(at + 2) shr 2 and 0x0F
        if (rateIndex >= SAMPLE_RATES.size) return null
        val size = (bytes.u8(at + 3) and 0x03 shl 11) or (bytes.u8(at + 4) shl 3) or (bytes.u8(at + 5) shr 5)
        if (size < 7 || at + size > bytes.size) return null
        val blocks = (bytes.u8(at + 6) and 0x03) + 1
        return AdtsFrame(at, size, blocks * SAMPLES_PER_BLOCK, SAMPLE_RATES[rateIndex])
    }

    private const val SAMPLES_PER_BLOCK = 1024
    private val SAMPLE_RATES = intArrayOf(
        96_000, 88_200, 64_000, 48_000, 44_100, 32_000, 24_000, 22_050, 16_000, 12_000, 11_025, 8_000, 7_350,
    )
}
