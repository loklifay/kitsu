package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import dev.loklifay.kitsu.domain.service.AudioDspConfig
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.SpectrumFrames
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The processing runs ahead of Media3's sink on whatever PCM the decoder gives and hands it on as the
 * chosen encoding; the path follows the mode at the next buffer, never inside one the sink still holds.
 */
class ProcessingAudioSinkTest {

    private val inner = mockk<AudioSink>(relaxed = true)
    private val frames = SpectrumFrames().apply { active = true }
    private val replayGain = ReplayGainState(mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true))
    private var wanted: ProcessingOutput? = ProcessingOutput.FLOAT
    private val dspSettings = AudioDspSettings()
    private val sink = ProcessingAudioSink(
        inner,
        AudioDspProcessor(dspSettings, replayGain),
        SpectrumProcessor(frames),
    ) { wanted }

    private val bands = FloatArray(SpectrumFrames.BAND_COUNT)
    private val waveform = FloatArray(SpectrumFrames.WAVEFORM_SIZE)
    private val configured = mutableListOf<AudioSink.AudioSinkConfig>()
    private val handed = mutableListOf<ByteBuffer>()
    private var accepts = true

    /** What reached the inner sink, in order: `configure`, `discontinuity`, `end`, or the frames of a buffer. */
    private val events = mutableListOf<String>()

    @BeforeEach
    fun setUp() {
        every { inner.configure(any<AudioSink.AudioSinkConfig>()) } answers {
            configured.add(firstArg())
            events += "configure"
        }
        every { inner.handleBuffer(any(), any(), any()) } answers {
            val buffer = firstArg<ByteBuffer>()
            handed += buffer
            if (accepts) {
                events += "${buffer.remaining() / FLOAT_STEREO_FRAME}"
                buffer.position(buffer.limit())
            }
            accepts
        }
        every { inner.handleDiscontinuity() } answers { events += "discontinuity" }
        every { inner.playToEndOfStream() } answers { events += "end" }
    }

    /** Processing that changes the samples, so the limiter is in the path and holds its look-ahead back. */
    private fun processing() {
        dspSettings.config = AudioDspConfig(gainPercent = 50)
    }

    private fun pcm(encoding: Int, encoderDelay: Int = 0): AudioSink.AudioSinkConfig {
        val item = MediaItem.Builder().setMediaId("1").build()
        val timeline = SinglePeriodTimeline(C.TIME_UNSET, true, false, false, null, item)
        return AudioSink.AudioSinkConfig.Builder(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(encoding)
                .setChannelCount(2)
                .setSampleRate(SAMPLE_RATE)
                .setEncoderDelay(encoderDelay)
                .build(),
        )
            .setTimeline(timeline)
            .setMediaPeriodId(MediaSource.MediaPeriodId(timeline.getUidOfPeriod(0)))
            .build()
    }

    private fun shorts(vararg samples: Short): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size * Short.SIZE_BYTES).order(ByteOrder.nativeOrder()).apply {
            samples.forEach { putShort(it) }
            flip()
        }

    private fun floats(samples: FloatArray): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).apply {
            samples.forEach { putFloat(it) }
            flip()
        }

    private fun ByteBuffer.readFloats(): FloatArray {
        val copy = duplicate().order(ByteOrder.nativeOrder()).apply { position(0) }
        return FloatArray(copy.limit() / Float.SIZE_BYTES) { copy.float }
    }

    @Test
    fun `16-bit PCM reaches the sink as float, sample for sample`() {
        sink.configure(pcm(C.ENCODING_PCM_16BIT))

        assertTrue(sink.handleBuffer(shorts(16_384, -8_192), 0L, 1))

        assertEquals(C.ENCODING_PCM_FLOAT, configured.single().format.pcmEncoding)
        assertArrayEquals(floatArrayOf(0.5f, -0.25f), handed.single().readFloats())
    }

    @Test
    fun `16 bits chosen, the sink is told 16 bits`() {
        wanted = ProcessingOutput.DITHERED_16

        sink.configure(pcm(C.ENCODING_PCM_FLOAT))

        assertEquals(C.ENCODING_PCM_16BIT, configured.single().format.pcmEncoding)
    }

    @Test
    fun `the pure path hands the decoder's buffer on as it came`() {
        wanted = null
        val config = pcm(C.ENCODING_PCM_FLOAT)
        val buffer = floats(floatArrayOf(0.1f, 0.2f))

        sink.configure(config)
        sink.handleBuffer(buffer, 0L, 1)

        assertEquals(config, configured.single())
        assertSame(buffer, handed.single())
    }

    @Test
    fun `compressed audio is never processed`() {
        val config = AudioSink.AudioSinkConfig.Builder(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_MPEG)
                .setChannelCount(2)
                .setSampleRate(SAMPLE_RATE)
                .build(),
        ).build()
        val buffer = ByteBuffer.allocateDirect(4)

        sink.configure(config)
        sink.handleBuffer(buffer, 0L, 1)

        assertSame(buffer, handed.single())
    }

    /** The stream's start is long gone mid-track; `DefaultAudioSink` would trim its encoder delay again. */
    @Test
    fun `a mid-stream switch reconfigures the sink without the encoder delay`() {
        sink.configure(pcm(C.ENCODING_PCM_FLOAT, encoderDelay = 1_024))
        sink.handleBuffer(floats(floatArrayOf(0.1f, 0.2f)), 0L, 1)

        wanted = ProcessingOutput.DITHERED_16
        sink.handleBuffer(floats(floatArrayOf(0.1f, 0.2f)), 1_000L, 1)

        assertEquals(1_024, configured.first().format.encoderDelay)
        assertEquals(C.ENCODING_PCM_16BIT, configured.last().format.pcmEncoding)
        assertEquals(0, configured.last().format.encoderDelay)
        verify(exactly = 0) { inner.flush() }
    }

    @Test
    fun `a switch that keeps the encoding leaves the sink alone`() {
        val buffer = floats(floatArrayOf(0.1f, 0.2f))
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        sink.handleBuffer(floats(floatArrayOf(0.1f, 0.2f)), 0L, 1)

        wanted = null
        sink.handleBuffer(buffer, 1_000L, 1)

        assertEquals(1, configured.size)
        assertSame(buffer, handed.last())
    }

    @Test
    fun `processed audio the sink took only part of is offered again before anything new`() {
        sink.configure(pcm(C.ENCODING_PCM_16BIT))
        accepts = false
        val input = shorts(100, 200)

        assertFalse(sink.handleBuffer(input, 0L, 1))
        assertTrue(sink.hasPendingData())
        accepts = true
        wanted = null

        assertTrue(sink.handleBuffer(input, 0L, 1))
        assertSame(handed[0], handed[1])
        assertEquals(1, configured.size)
    }

    @Test
    fun `an untouched buffer the sink holds keeps its path until it is taken`() {
        wanted = null
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        accepts = false
        val input = floats(floatArrayOf(0.1f, 0.2f))
        sink.handleBuffer(input, 0L, 1)

        wanted = ProcessingOutput.DITHERED_16
        accepts = true
        sink.handleBuffer(input, 0L, 1)

        assertSame(input, handed[1])
        assertEquals(1, configured.size)
    }

    @Test
    fun `the processors learn where in the item the first buffer sits`() {
        val config = pcm(C.ENCODING_PCM_FLOAT)
        sink.setOutputStreamOffsetUs(STREAM_OFFSET_US)
        sink.configure(config)

        sink.handleBuffer(floats(FloatArray(SAMPLE_RATE * 2) { 0.03f }), STREAM_OFFSET_US + SEEK_US, 1)

        assertNotNull(frames.read("1", SEEK_US + 500_000, bands, waveform))
        assertNull(frames.read("1", 400_000, bands, waveform))
    }

    @Test
    fun `a flush starts the stream over at the next buffer`() {
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        sink.handleBuffer(floats(FloatArray(SAMPLE_RATE * 2) { 0.03f }), 0L, 1)

        sink.flush()
        sink.handleBuffer(floats(FloatArray(SAMPLE_RATE * 2) { 0.03f }), SEEK_US, 1)

        verify { inner.flush() }
        assertNotNull(frames.read("1", SEEK_US + 500_000, bands, waveform))
    }

    /** The next track's encoder delay is trimmed by the inner sink, so the last track's tail must be in before it. */
    @Test
    fun `the next stream reaches the sink only after the audio held back of the last one`() {
        processing()
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        sink.handleBuffer(floats(FloatArray(2 * 1_000) { 0.1f }), 0L, 1)

        sink.handleDiscontinuity()
        sink.configure(pcm(C.ENCODING_PCM_FLOAT, encoderDelay = 576))
        assertEquals(listOf("configure", "${1_000 - DELAY_FRAMES}"), events)

        assertTrue(sink.handleBuffer(floats(FloatArray(2 * 1_000) { 0.1f }), 1_000_000L, 1))
        val live = "${1_000 - DELAY_FRAMES}"
        assertEquals(listOf("configure", live, "$DELAY_FRAMES", "discontinuity", "configure", live), events)
        assertEquals(576, configured.last().format.encoderDelay)
    }

    @Test
    fun `the end of the stream hands the held audio on before the sink plays out`() {
        processing()
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        sink.handleBuffer(floats(FloatArray(2 * 1_000) { 0.1f }), 0L, 1)

        assertFalse(sink.isEnded())
        sink.playToEndOfStream()

        assertEquals(listOf("configure", "${1_000 - DELAY_FRAMES}", "$DELAY_FRAMES", "end"), events)
    }

    @Test
    fun `the pure path starts after the held audio is handed on`() {
        processing()
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        sink.handleBuffer(floats(FloatArray(2 * 1_000) { 0.1f }), 0L, 1)

        wanted = null
        val untouched = floats(FloatArray(2 * 1_000) { 0.1f })
        sink.handleBuffer(untouched, 1_000L, 1)

        assertEquals(listOf("configure", "${1_000 - DELAY_FRAMES}", "$DELAY_FRAMES", "1000"), events)
        assertSame(untouched, handed.last())
    }

    @Test
    fun `a full sink takes the held audio over several calls and the next stream waits`() {
        processing()
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        sink.handleBuffer(floats(FloatArray(2 * 1_000) { 0.1f }), 0L, 1)
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        val next = floats(FloatArray(2 * 1_000) { 0.1f })

        accepts = false
        assertFalse(sink.handleBuffer(next, 1_000_000L, 1))
        assertEquals(1, configured.size)
        accepts = true

        assertTrue(sink.handleBuffer(next, 1_000_000L, 1))
        assertEquals(2, configured.size)
    }

    @Test
    fun `a flush drops the held audio and lets the next stream in at once`() {
        processing()
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        sink.handleBuffer(floats(FloatArray(2 * 1_000) { 0.1f }), 0L, 1)

        sink.flush()
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))

        assertEquals(2, configured.size)
        assertFalse(sink.hasPendingData())
    }

    /** A renderer whose sink claims audio is ready stays ready, and the player stands still in silence. */
    @Test
    fun `the look-ahead held after a seek is not audio waiting to play`() {
        processing()
        sink.configure(pcm(C.ENCODING_PCM_FLOAT))
        sink.handleBuffer(floats(FloatArray(2 * 1_000) { 0.1f }), 0L, 1)

        sink.flush()
        every { inner.hasPendingData() } returns false
        assertTrue(sink.handleBuffer(floats(FloatArray(2 * 10) { 0.1f }), SEEK_US, 1))

        assertFalse(sink.hasPendingData())
        assertFalse(sink.isEnded())
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val FLOAT_STEREO_FRAME = 2 * Float.SIZE_BYTES

        /** 5 ms of look-ahead plus the true-peak detector's frames. */
        const val DELAY_FRAMES = 240 + TruePeakDetector.LATENCY
        const val STREAM_OFFSET_US = 1_000_000_000_000L
        const val SEEK_US = 60_000_000L
    }
}
