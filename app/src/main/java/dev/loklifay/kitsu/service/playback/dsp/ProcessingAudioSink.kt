package dev.loklifay.kitsu.service.playback.dsp

import android.media.AudioTrack
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.ToFloatPcmAudioProcessor
import com.google.common.collect.ImmutableList
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import dev.loklifay.kitsu.util.KitsuLog
import java.nio.ByteBuffer

/**
 * Converts PCM to float, runs [dsp] and hands [sink] float or 16 bits; Media3 1.11's `DefaultAudioSink` skips its
 * chain for float. The limiter's held frames drain into [sink] before the next stream's discontinuity and configure.
 */
@UnstableApi
class ProcessingAudioSink(
    private val sink: AudioSink,
    private val dsp: AudioDspProcessor,
    spectrum: SpectrumProcessor,
    probe: AudioSinkProbe? = null,
    private val wantedOutput: () -> ProcessingOutput?,
) : ForwardingAudioSink(sink) {

    private val pipeline = AudioProcessingPipeline(ImmutableList.of(ToFloatPcmAudioProcessor(), dsp, spectrum))
    private val period = Timeline.Period()

    /** The stream as the renderer configured it, before this sink changed its encoding. */
    private var streamConfig: AudioSink.AudioSinkConfig? = null
    private var sampleRate = 0
    private var channelCount = 0
    private var inputFrameBytes = 1

    /** What the stream is delivered as; null while it passes on untouched. */
    private var path: ProcessingOutput? = null
    private var sinkEncoding = C.ENCODING_INVALID

    /** A switch failed; the stream keeps its path until it is configured again; no retry per buffer. */
    private var switchRefused = false
    private var streamStartPending = false
    private var outputStreamOffsetUs = 0L

    /** Processed audio [sink] has taken only part of; it is offered again until it takes the rest. */
    private var pending: ByteBuffer? = null
    private var pendingTimeUs = 0L

    /** The same for an untouched buffer, which [sink] holds on to meanwhile, so the path must not change. */
    private var passingThrough = false

    /** What the renderer said about the next stream, held until [sink] has taken all of this one. */
    private var nextStream: AudioSink.AudioSinkConfig? = null
    private var discontinuityPending = false

    private var draining = false
    private var drainContinues = false
    private var drainTimeUs = 0L

    /** The next stream start carries the processors' state on: the audio before it was drained, not dropped. */
    private var continuesStream = false

    /** Where the last processed buffer ended, so that the frames held back of it can be stamped. */
    private var inputEndUs = 0L

    private val stallWatch = StallWatch()
    private var buffersSinceFlush = 0
    private var refusedInARow = 0

    init {
        probe?.attach(::describeState)
    }

    override fun configure(config: AudioSink.AudioSinkConfig) {
        if (holdsAudio()) {
            nextStream = config
            return
        }
        nextStream = null
        startNewStream(config)
    }

    override fun handleDiscontinuity() {
        if (holdsAudio()) discontinuityPending = true else super.handleDiscontinuity()
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        buffersSinceFlush++
        return takeBuffer(buffer, presentationTimeUs, encodedAccessUnitCount).also { taken ->
            refusedInARow = if (taken) 0 else refusedInARow + 1
        }
    }

    private fun takeBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        pending?.let { return handOn(it, pendingTimeUs, encodedAccessUnitCount) }
        if (!readyForBuffer()) return false
        if (path == null) {
            continuesStream = false
            val handled = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            passingThrough = !handled
            return handled
        }
        if (streamStartPending) startStream(presentationTimeUs)
        inputEndUs = presentationTimeUs + durationUs(buffer.remaining() / inputFrameBytes)
        val outputTimeUs = presentationTimeUs - durationUs(dsp.heldFrames)
        pipeline.queueInput(buffer)
        return handOn(pipeline.output, outputTimeUs, encodedAccessUnitCount)
    }

    override fun playToEndOfStream() {
        if (drain(continues = false)) super.playToEndOfStream()
    }

    /** Excludes the limiter's look-ahead: only more input pushes it out, so counting it freezes a READY player. */
    override fun hasPendingData(): Boolean = pending != null || draining || super.hasPendingData()

    override fun isEnded(): Boolean = pending == null && !holdsAudio() && super.isEnded()

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        this.outputStreamOffsetUs = outputStreamOffsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun play() {
        stallWatch.play()
        super.play()
    }

    override fun pause() {
        stallWatch.pause()
        super.pause()
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
        super.getCurrentPositionUs(sourceEnded).also { if (stallWatch.stalled(it)) reportStall(it) }

    private fun reportStall(positionUs: Long) {
        val message = "Playing, yet the position stands still at $positionUs us: ${describeState()}"
        KitsuLog.w(TAG, message, category = ErrorCategory.PLAYBACK)
    }

    private fun describeState(): String = "path=$path, pending=${pending != null}, draining=$draining, " +
        "nextStream=${nextStream != null}, discontinuityPending=$discontinuityPending, " +
        "streamStartPending=$streamStartPending, heldFrames=${dsp.heldFrames}, " +
        "innerPending=${super.hasPendingData()}, buffersSinceFlush=$buffersSinceFlush, refusedInARow=$refusedInARow"

    /** The held audio goes with the rest; a stream configured meanwhile starts at the next buffer. */
    override fun flush() {
        super.flush()
        stallWatch.flush()
        buffersSinceFlush = 0
        refusedInARow = 0
        pending = null
        passingThrough = false
        draining = false
        discontinuityPending = false
        continuesStream = false
        streamStartPending = path != null
    }

    override fun reset() {
        super.reset()
        pipeline.reset()
        streamConfig = null
        path = null
        sinkEncoding = C.ENCODING_INVALID
        switchRefused = false
        streamStartPending = false
        pending = null
        passingThrough = false
        nextStream = null
        discontinuityPending = false
        draining = false
        continuesStream = false
    }

    private fun startNewStream(config: AudioSink.AudioSinkConfig) {
        streamConfig = config
        switchRefused = false
        val pcm = config.format.isLinearPcm()
        if (pcm) {
            sampleRate = config.format.sampleRate
            channelCount = config.format.channelCount
            inputFrameBytes = Util.getPcmFrameSize(config.format.pcmEncoding, channelCount)
        }
        deliver(config, if (pcm) wantedOutput() else null, midStream = false)
    }

    /** Passes the next stream's discontinuity and configuration on once [sink] has all of this stream. */
    private fun startNextStream(): Boolean {
        if (nextStream == null && !discontinuityPending) return true
        if (!drain(continues = true)) return false
        if (discontinuityPending) {
            discontinuityPending = false
            super.handleDiscontinuity()
        }
        val config = nextStream ?: return true
        nextStream = null
        try {
            startNewStream(config)
        } catch (e: AudioSink.ConfigurationException) {
            // Deferred past `configure`, a refusal can only surface as a failed buffer.
            throw AudioSink.InitializationException(
                "The sink refused the next stream",
                AudioTrack.STATE_UNINITIALIZED,
                config.format,
                false,
                e,
            )
        }
        return true
    }

    /** False while something that must reach [sink] ahead of a new buffer is still on its way. */
    private fun readyForBuffer(): Boolean =
        (!draining || drain(drainContinues)) && startNextStream() && (passingThrough || followWantedOutput())

    private fun holdsAudio(): Boolean = draining || (path != null && !streamStartPending && dsp.heldFrames > 0)

    /** Hands [sink] what the processors still hold; false while it has not taken all of it yet. */
    private fun drain(continues: Boolean): Boolean {
        if (!draining) {
            if (!holdsAudio()) return true
            draining = true
            drainContinues = continues
            drainTimeUs = inputEndUs - durationUs(dsp.heldFrames)
            pipeline.queueEndOfStream()
        }
        while (!pipeline.isEnded) {
            val output = pipeline.output
            if (!output.hasRemaining()) continue
            val frames = output.limit() / Util.getPcmFrameSize(sinkEncoding, channelCount)
            if (!super.handleBuffer(output, drainTimeUs, 1)) return false
            drainTimeUs += durationUs(frames)
        }
        draining = false
        streamStartPending = true
        continuesStream = drainContinues
        return true
    }

    private fun handOn(output: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val handled = !output.hasRemaining() || super.handleBuffer(output, presentationTimeUs, encodedAccessUnitCount)
        pending = if (handled) null else output
        pendingTimeUs = presentationTimeUs
        return handled
    }

    /** False while the audio held back on the old path is still on its way to [sink]. */
    private fun followWantedOutput(): Boolean {
        val config = streamConfig?.takeIf { !switchRefused && it.format.isLinearPcm() }
        val wanted = wantedOutput()
        if (config == null || wanted == path) return true
        if (!drain(continues = true)) return false
        try {
            deliver(config, wanted, midStream = true)
        } catch (e: AudioSink.ConfigurationException) {
            KitsuLog.w(TAG, "The sink refused the stream as $wanted; it stays as $path", e, ErrorCategory.PLAYBACK)
            switchRefused = true
            path?.let { configurePipeline(config.format, it) }
        }
        return true
    }

    private fun deliver(config: AudioSink.AudioSinkConfig, wanted: ProcessingOutput?, midStream: Boolean) {
        val processed = wanted?.let { configurePipeline(config.format, it) }
        val format = processed ?: config.format
        // Past the stream's start its encoder delay is music: `DefaultAudioSink` would trim it again.
        val sinkFormat = if (midStream) format.buildUpon().setEncoderDelay(0).build() else format
        if (!midStream || sinkFormat.pcmEncoding != sinkEncoding) sink.configure(config.withFormat(sinkFormat))
        sinkEncoding = sinkFormat.pcmEncoding
        path = if (processed != null) wanted else null
        if (wanted != null && processed == null) switchRefused = true
    }

    /** The format the processors will hand on, applied at the stream's next buffer; null if they cannot take it. */
    private fun configurePipeline(format: Format, output: ProcessingOutput): Format? {
        dsp.processingOutput = output
        val processed = try {
            pipeline.configure(AudioProcessor.AudioFormat(format))
        } catch (e: AudioProcessor.UnhandledAudioFormatException) {
            val message = "Encoding ${format.pcmEncoding} cannot be processed; it plays untouched"
            KitsuLog.w(TAG, message, e, ErrorCategory.PLAYBACK)
            return null
        }
        streamStartPending = true
        return format.buildUpon().setPcmEncoding(processed.encoding).build()
    }

    /** Tells the processors which item the stream is and where in it this buffer sits, as `DefaultAudioSink` does. */
    private fun startStream(presentationTimeUs: Long) {
        streamStartPending = false
        dsp.continuesStream = continuesStream
        continuesStream = false
        val config = streamConfig ?: return
        val periodUid = config.mediaPeriodId?.periodUid
        var positionUs = presentationTimeUs - outputStreamOffsetUs
        if (periodUid != null && config.timeline != Timeline.EMPTY) {
            positionUs += config.timeline.getPeriodByUid(periodUid, period).positionInWindowUs
        }
        pipeline.flush(
            AudioProcessor.StreamMetadata.Builder()
                .setTimeline(config.timeline)
                .setPeriodUid(periodUid)
                .setPositionOffsetUs(positionUs)
                .build(),
        )
    }

    private fun durationUs(frames: Int): Long =
        if (sampleRate > 0) Util.sampleCountToDurationUs(frames.toLong(), sampleRate) else 0L

    private companion object {
        const val TAG = "ProcessingAudioSink"

        fun Format.isLinearPcm(): Boolean =
            sampleMimeType == MimeTypes.AUDIO_RAW && Util.isEncodingLinearPcm(pcmEncoding)

        /** Leaves out the buffer size override: only the deprecated `configure` overload sets it (Media3 1.11). */
        fun AudioSink.AudioSinkConfig.withFormat(format: Format): AudioSink.AudioSinkConfig =
            AudioSink.AudioSinkConfig.Builder(format)
                .setOutputChannelMapping(outputChannelMapping)
                .setTimeline(timeline)
                .setMediaPeriodId(mediaPeriodId)
                .build()
    }
}
