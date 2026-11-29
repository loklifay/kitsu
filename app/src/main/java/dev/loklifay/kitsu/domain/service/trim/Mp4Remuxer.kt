package dev.loklifay.kitsu.domain.service.trim

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import dev.loklifay.kitsu.util.selectFirstAudioTrack
import java.io.File
import java.nio.ByteBuffer

/** Cuts the AAC in an MP4/M4A by copying coded samples; MediaMuxer writes no tags, and ALAC goes to the re-encoder. */
internal object Mp4Remuxer : LosslessCutter {

    override fun cut(source: File, target: File, plan: TrimPlan) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(source.path)
            val format = aacFormat(extractor)
            val frameUs = AAC_FRAME_SAMPLES * MICROS_PER_SECOND / format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val output = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            val track = output.addTrack(format)
            output.start()
            val copier = SpanCopier(extractor, output, track, frameUs, bufferFor(format))
            plan.spans.forEach(copier::copy)
            if (copier.written == 0) throw NothingLeftToKeepException()
            output.stop()
        } finally {
            muxer?.releaseQuietly()
            extractor.release()
        }
    }

    private fun aacFormat(extractor: MediaExtractor): MediaFormat {
        val format = extractor.selectFirstAudioTrack()
        val mime = format?.getString(MediaFormat.KEY_MIME)
        if (format == null || mime != MediaFormat.MIMETYPE_AUDIO_AAC) throw UnsupportedTrimException("Not AAC: $mime")
        return format
    }

    private fun bufferFor(format: MediaFormat): ByteBuffer {
        val declared = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
        } else {
            DEFAULT_BUFFER
        }
        return ByteBuffer.allocate(declared.coerceAtLeast(DEFAULT_BUFFER))
    }

    /** Copies span after span, laying each one straight after the last on the output clock. */
    private class SpanCopier(
        private val extractor: MediaExtractor,
        private val muxer: MediaMuxer,
        private val track: Int,
        private val frameUs: Long,
        private val buffer: ByteBuffer,
    ) {
        private val info = MediaCodec.BufferInfo()
        private var outputUs = 0L
        var written = 0
            private set

        /** A sample goes in when its middle falls inside the span, like every other cutter's frames. */
        fun copy(span: KeptSpan) {
            extractor.seekTo(span.startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var size = extractor.readSampleData(buffer, 0)
            while (size >= 0 && extractor.sampleTime + frameUs / 2 < span.endUs) {
                if (extractor.sampleTime + frameUs / 2 >= span.startUs) {
                    info.set(0, size, outputUs, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    muxer.writeSampleData(track, buffer, info)
                    outputUs += frameUs
                    written++
                }
                extractor.advance()
                size = extractor.readSampleData(buffer, 0)
            }
        }
    }

    private const val AAC_FRAME_SAMPLES = 1024
    private const val DEFAULT_BUFFER = 64 * 1024
}
