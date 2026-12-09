package dev.loklifay.kitsu.domain.service.trim

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import dev.loklifay.kitsu.util.decodePcm
import dev.loklifay.kitsu.util.withAudioDecoder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Trims formats with no lossless cutter by decode and AAC re-encode into an M4A; a lossy generation, so only to a new
 * file.
 */
internal object AacTranscoder {

    suspend fun transcode(source: File, target: File, plan: TrimPlan) {
        val sink = EncoderSink(target)
        try {
            withAudioDecoder(source.path) { extractor, codec, format ->
                var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var spanIndex = 0
                decodePcm(
                    extractor = extractor,
                    codec = codec,
                    onFormat = { output ->
                        sampleRate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    },
                    onBuffer = { window, byteCount, encoding, presentationTimeUs ->
                        sink.ensureStarted(sampleRate, channels)
                        val frames = encoding.sampleCount(byteCount) / channels
                        val kept = ShortArrayBuilder(frames * channels)
                        for (frame in 0 until frames) {
                            val timeUs = presentationTimeUs + frame * MICROS_PER_SECOND / sampleRate
                            while (spanIndex < plan.spans.size && plan.spans[spanIndex].endUs <= timeUs) spanIndex++
                            val span = plan.spans.getOrNull(spanIndex) ?: break
                            if (timeUs >= span.startUs) {
                                for (channel in 0 until channels) {
                                    kept.add(toShort(encoding.sampleAt(window, frame * channels + channel)))
                                }
                            }
                        }
                        sink.encode(kept.toByteArray())
                        spanIndex < plan.spans.size
                    },
                )
                sink.finish()
            } ?: throw UnsupportedTrimException("No audio track")
        } finally {
            sink.release()
        }
    }

    private fun toShort(sample: Float): Short = (sample * Short.MAX_VALUE).roundToInt()
        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

    /** An AAC-LC encoder feeding an MP4 muxer, started once the decoder has said what it produces. */
    private class EncoderSink(private val target: File) {
        private var encoder: MediaCodec? = null
        private var muxer: MediaMuxer? = null
        private var track = -1
        private var bytesPerFrame = 0
        private var sampleRate = 0
        private var queuedFrames = 0L
        private val info = MediaCodec.BufferInfo()

        fun ensureStarted(rate: Int, channels: Int) {
            if (encoder != null) return
            if (rate > MAX_AAC_RATE || channels > 2) {
                throw UnsupportedTrimException("Cannot encode $rate Hz × $channels")
            }
            sampleRate = rate
            bytesPerFrame = channels * Short.SIZE_BYTES
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, BITRATE_PER_CHANNEL * channels)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, INPUT_CHUNK)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }

        fun encode(pcm: ByteArray) {
            val codec = encoder ?: return
            var offset = 0
            while (offset < pcm.size) {
                val index = codec.dequeueInputBuffer(TIMEOUT_US)
                if (index < 0) {
                    drain(endOfStream = false)
                    continue
                }
                val buffer = requireNotNull(codec.getInputBuffer(index))
                val length = minOf(buffer.remaining(), pcm.size - offset, INPUT_CHUNK) / bytesPerFrame * bytesPerFrame
                buffer.put(pcm, offset, length)
                codec.queueInputBuffer(index, 0, length, queuedFrames * MICROS_PER_SECOND / sampleRate, 0)
                queuedFrames += length / bytesPerFrame
                offset += length
                drain(endOfStream = false)
            }
        }

        fun finish() {
            val codec = encoder ?: throw UnsupportedTrimException("Nothing decoded")
            if (queuedFrames == 0L) throw NothingLeftToKeepException()
            var index = codec.dequeueInputBuffer(TIMEOUT_US)
            while (index < 0) {
                drain(endOfStream = false)
                index = codec.dequeueInputBuffer(TIMEOUT_US)
            }
            val endUs = queuedFrames * MICROS_PER_SECOND / sampleRate
            codec.queueInputBuffer(index, 0, 0, endUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(endOfStream = true)
            muxer?.stop()
        }

        private fun drain(endOfStream: Boolean) {
            val codec = encoder ?: return
            val output = muxer ?: return
            while (true) {
                val index = codec.dequeueOutputBuffer(info, if (endOfStream) TIMEOUT_US else 0)
                when {
                    index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return

                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = output.addTrack(codec.outputFormat)
                        output.start()
                    }

                    index >= 0 -> {
                        val buffer: ByteBuffer? = codec.getOutputBuffer(index)
                        val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        val payload = buffer?.takeIf { info.size > 0 && !config }
                        if (payload != null && track >= 0) {
                            output.writeSampleData(track, payload, info)
                        }
                        codec.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        fun release() {
            encoder?.release()
            muxer?.releaseQuietly()
        }
    }

    /** A growable little-endian 16-bit PCM buffer, so one decoded window becomes one encoder write. */
    private class ShortArrayBuilder(capacity: Int) {
        private val buffer = ByteBuffer.allocate(capacity * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        fun add(value: Short) {
            buffer.putShort(value)
        }
        fun toByteArray(): ByteArray = buffer.array().copyOf(buffer.position())
    }

    private const val MAX_AAC_RATE = 48_000
    private const val BITRATE_PER_CHANNEL = 128_000
    private const val INPUT_CHUNK = 16 * 1024
    private const val TIMEOUT_US = 10_000L
}
