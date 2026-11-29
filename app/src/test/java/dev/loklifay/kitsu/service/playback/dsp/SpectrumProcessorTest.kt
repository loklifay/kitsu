package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import dev.loklifay.kitsu.domain.service.SpectrumFrames
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The tap hands the audio on untouched, and stamps its frames with the track and the position the
 * sink said the stream starts at (a seek included) rather than with when they were analysed.
 */
class SpectrumProcessorTest {

    private val frames = SpectrumFrames().apply { active = true }
    private val stereo = AudioProcessor.AudioFormat(SAMPLE_RATE, 2, C.ENCODING_PCM_16BIT)
    private val bands = FloatArray(SpectrumFrames.BAND_COUNT)
    private val waveform = FloatArray(SpectrumFrames.WAVEFORM_SIZE)

    @Test
    fun `the audio passes through unchanged`() {
        val processor = processor().apply { startStream("1", positionUs = 0) }
        val samples = ShortArray(512) { (it * 37).toShort() }

        assertArrayEquals(samples, processor.process(samples))
    }

    @Test
    fun `frames carry the position the stream started at`() {
        val processor = processor().apply { startStream("1", positionUs = SEEK_US) }

        processor.process(ShortArray(SAMPLE_RATE * 2) { 1000 })

        assertNotNull(frames.read("1", SEEK_US + 500_000, bands, waveform))
        assertNull(frames.read("1", 400_000, bands, waveform))
    }

    /** The processing hands float on unless 16 bits were chosen, and the tap sits behind it. */
    @Test
    fun `float audio passes through and is analysed`() {
        val processor = SpectrumProcessor(frames).apply {
            configure(AudioProcessor.AudioFormat(SAMPLE_RATE, 2, C.ENCODING_PCM_FLOAT))
            startStream("1", positionUs = 0)
        }
        val samples = FloatArray(SAMPLE_RATE * 2) { if (it % 4 < 2) 0.03f else -0.03f }

        processor.queueInput(
            ByteBuffer.allocateDirect(samples.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).apply {
                samples.forEach { putFloat(it) }
                flip()
            },
        )
        val output = processor.output

        assertArrayEquals(samples, FloatArray(output.remaining() / Float.SIZE_BYTES) { output.float })
        assertNotNull(frames.read("1", 500_000, bands, waveform))
    }

    @Test
    fun `nothing is analysed while no visualiser watches`() {
        frames.active = false
        val processor = processor().apply { startStream("1", positionUs = 0) }

        processor.process(ShortArray(SAMPLE_RATE * 2) { 1000 })

        assertNull(frames.read("1", 500_000, bands, waveform))
    }

    private fun processor() = SpectrumProcessor(frames).apply { configure(stereo) }

    private fun SpectrumProcessor.startStream(mediaId: String, positionUs: Long) {
        val item = MediaItem.Builder().setMediaId(mediaId).build()
        val timeline = SinglePeriodTimeline(C.TIME_UNSET, true, false, false, null, item)
        flush(
            AudioProcessor.StreamMetadata.Builder()
                .setTimeline(timeline)
                .setPeriodUid(timeline.getUidOfPeriod(0))
                .setPositionOffsetUs(positionUs)
                .build(),
        )
    }

    private fun SpectrumProcessor.process(samples: ShortArray): ShortArray {
        queueInput(
            ByteBuffer.allocateDirect(samples.size * Short.SIZE_BYTES).order(ByteOrder.nativeOrder()).apply {
                samples.forEach { putShort(it) }
                flip()
            },
        )
        val output = output
        return ShortArray(output.remaining() / Short.SIZE_BYTES) { output.short }
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val SEEK_US = 60_000_000L
    }
}
