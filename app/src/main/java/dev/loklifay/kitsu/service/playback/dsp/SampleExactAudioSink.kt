package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import dev.loklifay.kitsu.service.MediaItemMapper.cue
import java.nio.ByteBuffer

/**
 * Cuts decoded PCM on the sample (cue stretch, skip-silence end, reset position) where Media3 cuts whole buffers
 * (a FLAC frame is up to ~93 ms). A clipped end is taken only once the [setTimeline] window agrees.
 */
@UnstableApi
class SampleExactAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {

    private val period = Timeline.Period()
    private val window = Timeline.Window()
    private var outputStreamOffsetUs = 0L

    /** The renderer time a reset asked playback to start at, until the stream reaches it. */
    private var resetPositionUs = C.TIME_UNSET
    private var streamPeriodUid: Any? = null
    private var clipStartUs = 0L
    private var clipEndUs = C.TIME_END_OF_SOURCE

    /** 0 while the stream is not linear PCM, which cannot be cut. */
    private var frameBytes = 0
    private var sampleRate = 0

    /** The inner sink took only part of the last buffer; the renderer offers the rest, stamped as first handed on. */
    private var retrying = false
    private var retryTimeUs = 0L

    /** Called after the renderer's reset has flushed the sink: nothing before [positionUs] may play. */
    fun startAt(positionUs: Long) {
        resetPositionUs = positionUs
    }

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val format = config.format
        val pcm = format.sampleMimeType == MimeTypes.AUDIO_RAW && Util.isEncodingLinearPcm(format.pcmEncoding)
        frameBytes = if (pcm) Util.getPcmFrameSize(format.pcmEncoding, format.channelCount) else 0
        sampleRate = format.sampleRate
        streamPeriodUid = config.mediaPeriodId?.periodUid
        clipStartUs = 0L
        clipEndUs = C.TIME_END_OF_SOURCE
        setTimeline(config.timeline)
        super.configure(config)
    }

    /** Takes the stream's bounds from [timeline]; a timeline that no longer holds the stream changes nothing. */
    fun setTimeline(timeline: Timeline) {
        val periodUid = streamPeriodUid ?: return
        val index = timeline.getIndexOfPeriod(periodUid)
        if (index == C.INDEX_UNSET) return
        timeline.getWindow(timeline.getPeriod(index, period).windowIndex, window)
        val cue = window.mediaItem.cue()
        val clippedEndUs = window.mediaItem.clippingConfiguration.endPositionUs
        val windowEndUs = if (window.durationUs == C.TIME_UNSET) {
            C.TIME_UNSET
        } else {
            window.positionInFirstPeriodUs + window.durationUs
        }
        clipStartUs = cue?.startUs ?: 0L
        clipEndUs = if (clippedEndUs != C.TIME_END_OF_SOURCE && clippedEndUs == windowEndUs) {
            clippedEndUs
        } else {
            cue?.endUs ?: C.TIME_END_OF_SOURCE
        }
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (retrying) return handOn(buffer, retryTimeUs, encodedAccessUnitCount)
        if (frameBytes == 0 || sampleRate <= 0) return handOn(buffer, presentationTimeUs, encodedAccessUnitCount)
        val timeUs = cut(buffer, presentationTimeUs)
        return !buffer.hasRemaining() || handOn(buffer, timeUs, encodedAccessUnitCount)
    }

    /** Narrows [buffer] to the samples that may sound, and stamps the first of them; empty when none may. */
    private fun cut(buffer: ByteBuffer, presentationTimeUs: Long): Long {
        val first = sampleAt(presentationTimeUs - outputStreamOffsetUs)
        val frames = buffer.remaining() / frameBytes
        val from = sampleAt(startUs()) - first
        if (resetPositionUs != C.TIME_UNSET && from <= 0) resetPositionUs = C.TIME_UNSET
        val skipped = from.coerceIn(0L, frames.toLong()).toInt()
        val kept = if (clipEndUs == C.TIME_END_OF_SOURCE) {
            frames
        } else {
            (sampleAt(clipEndUs) - first).coerceIn(skipped.toLong(), frames.toLong()).toInt()
        }
        val start = buffer.position()
        buffer.limit(start + kept * frameBytes)
        buffer.position(start + skipped * frameBytes)
        return if (skipped == 0) {
            presentationTimeUs
        } else {
            outputStreamOffsetUs + Util.sampleCountToDurationUs(first + skipped, sampleRate)
        }
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        this.outputStreamOffsetUs = outputStreamOffsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun flush() {
        super.flush()
        retrying = false
        resetPositionUs = C.TIME_UNSET
    }

    override fun reset() {
        super.reset()
        retrying = false
        resetPositionUs = C.TIME_UNSET
        frameBytes = 0
        streamPeriodUid = null
        clipStartUs = 0L
        clipEndUs = C.TIME_END_OF_SOURCE
    }

    private fun startUs(): Long =
        if (resetPositionUs == C.TIME_UNSET) clipStartUs else maxOf(clipStartUs, resetPositionUs - outputStreamOffsetUs)

    private fun handOn(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val handled = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        retrying = !handled
        retryTimeUs = presentationTimeUs
        return handled
    }

    /** Extractors stamp a sample by truncating its time; the nearest sample undoes that, and a sheet's rounding. */
    private fun sampleAt(timeUs: Long): Long =
        Math.floorDiv(timeUs * sampleRate + MICROS_PER_SECOND / 2, MICROS_PER_SECOND)

    private companion object {
        const val MICROS_PER_SECOND = 1_000_000L
    }
}
