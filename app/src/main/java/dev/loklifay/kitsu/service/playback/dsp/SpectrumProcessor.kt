package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import dev.loklifay.kitsu.domain.service.SpectrumFrames
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Analyses audio into [SpectrumFrames] while a visualiser watches. It sits at the end of the chain, so it sees
 * the processed signal, and frame counts are track positions because the AudioTrack applies speed later.
 */
@UnstableApi
class SpectrumProcessor(private val frames: SpectrumFrames) : BaseAudioProcessor() {

    private val period = Timeline.Period()
    private val window = Timeline.Window()
    private val ring = FloatArray(SpectrumAnalyzer.WINDOW)
    private val bands = FloatArray(SpectrumAnalyzer.BAND_COUNT)
    private val waveform = FloatArray(SpectrumAnalyzer.WAVEFORM_SIZE)

    private var analyzer: SpectrumAnalyzer? = null
    private var sampleRate = 0
    private var channels = 0
    private var floatInput = false
    private var hop = 0
    private var mediaId: String? = null
    private var streamStartUs = 0L
    private var framesSinceFlush = 0L
    private var ringPosition = 0
    private var sinceAnalysis = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        floatInput = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!floatInput && inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        if (inputAudioFormat.sampleRate != sampleRate) analyzer = SpectrumAnalyzer(inputAudioFormat.sampleRate)
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        hop = sampleRate / SpectrumAnalyzer.ANALYSES_PER_SECOND
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Media3 hands the shared EMPTY_BUFFER down the chain; copying it into itself would throw.
        if (!inputBuffer.hasRemaining()) return
        val start = inputBuffer.position()
        val limit = inputBuffer.limit()
        val frameCount = (limit - start) / inputAudioFormat.bytesPerFrame
        if (frames.active) analyse(inputBuffer.duplicate().order(ByteOrder.nativeOrder()), start, frameCount)
        framesSinceFlush += frameCount
        replaceOutputBuffer(limit - start).put(inputBuffer).flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        mediaId = streamMetadata.mediaItem(period, window)?.mediaId
        streamStartUs = streamMetadata.positionOffsetUs
        framesSinceFlush = 0
        sinceAnalysis = 0
        ring.fill(0f)
    }

    override fun onReset() {
        analyzer = null
        sampleRate = 0
        mediaId = null
    }

    private fun analyse(pcm: ByteBuffer, start: Int, frameCount: Int) {
        val analyzer = analyzer ?: return
        var offset = start
        for (frame in 0 until frameCount) {
            var sum = 0f
            for (channel in 0 until channels) {
                if (floatInput) {
                    sum += pcm.getFloat(offset)
                    offset += Float.SIZE_BYTES
                } else {
                    sum += pcm.getShort(offset) / SHORT_FULL_SCALE
                    offset += Short.SIZE_BYTES
                }
            }
            ring[ringPosition] = sum / channels
            ringPosition = (ringPosition + 1) % ring.size
            if (++sinceAnalysis >= hop) {
                sinceAnalysis = 0
                val bass = analyzer.analyze(ring, ringPosition, bands, waveform)
                // Stamped at the middle of the window, the moment the analysis describes best.
                val framesAtMiddle = framesSinceFlush + frame + 1 - SpectrumAnalyzer.WINDOW / 2
                val positionUs = streamStartUs + framesAtMiddle * MICROS_PER_SECOND / sampleRate
                frames.write(mediaId, positionUs, bands, waveform, bass)
            }
        }
    }

    private companion object {
        const val SHORT_FULL_SCALE = 32_768f
        const val MICROS_PER_SECOND = 1_000_000L
    }
}
