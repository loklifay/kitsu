package dev.loklifay.kitsu.service.playback.dsp

import android.content.Context
import android.os.Handler
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import dev.loklifay.kitsu.service.MediaItemMapper.cue
import java.nio.ByteBuffer

/**
 * Passes PCM before a reset on to [sink] so it can cut on the sample: Media3 1.11's `MediaCodecRenderer` drops a
 * whole buffer that starts before the reset position. A cue track is never bypassed: only decoded audio can be cut.
 */
@UnstableApi
class SampleExactAudioRenderer(
    context: Context,
    codecAdapterFactory: MediaCodecAdapter.Factory,
    mediaCodecSelector: MediaCodecSelector,
    enableDecoderFallback: Boolean,
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    private val sink: SampleExactAudioSink,
) : MediaCodecAudioRenderer(
    context,
    codecAdapterFactory,
    mediaCodecSelector,
    enableDecoderFallback,
    eventHandler,
    eventListener,
    sink,
) {

    private val period = Timeline.Period()
    private val window = Timeline.Window()

    override fun onTimelineChanged(timeline: Timeline) {
        super.onTimelineChanged(timeline)
        sink.setTimeline(timeline)
    }

    override fun onPositionReset(positionUs: Long, joining: Boolean, sampleStreamIsResetToKeyFrame: Boolean) {
        super.onPositionReset(positionUs, joining, sampleStreamIsResetToKeyFrame)
        // Media3 1.11: a reset jumps to the newest pending stream without telling the sink its offset.
        sink.setOutputStreamOffsetUs(outputStreamOffsetUs)
        sink.startAt(positionUs)
    }

    override fun processOutputBuffer(
        positionUs: Long,
        elapsedRealtimeUs: Long,
        codec: MediaCodecAdapter?,
        buffer: ByteBuffer?,
        bufferIndex: Int,
        bufferFlags: Int,
        sampleCount: Int,
        bufferPresentationTimeUs: Long,
        isDecodeOnlyBuffer: Boolean,
        isLastBuffer: Boolean,
        format: Format,
    ): Boolean {
        // Decode-only also marks buffers past a strict end; only those ahead of the reset go to the sink.
        val beforeReset = isDecodeOnlyBuffer &&
            bufferPresentationTimeUs < lastResetPositionUs &&
            buffer != null &&
            (codec != null || format.sampleMimeType == MimeTypes.AUDIO_RAW)
        return super.processOutputBuffer(
            positionUs,
            elapsedRealtimeUs,
            codec,
            buffer,
            bufferIndex,
            bufferFlags,
            sampleCount,
            bufferPresentationTimeUs,
            isDecodeOnlyBuffer && !beforeReset,
            isLastBuffer,
            format,
        )
    }

    override fun shouldUseBypass(format: Format): Boolean =
        (format.sampleMimeType == MimeTypes.AUDIO_RAW || !readsCueTrack()) && super.shouldUseBypass(format)

    private fun readsCueTrack(): Boolean {
        val periodUid = mediaPeriodId?.periodUid ?: return false
        return timeline.mediaItemOf(periodUid, period, window)?.cue() != null
    }
}
