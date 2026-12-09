package dev.loklifay.kitsu.util

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import dev.loklifay.kitsu.domain.model.TrackCue
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Returns the last announced encoding, which a caller that flushes must pass back in.
 * Only the audio inside [span] reaches [onBuffer], cut to the frame, with times counted from its start.
 */
suspend fun decodePcm(
    extractor: MediaExtractor,
    codec: MediaCodec,
    initialEncoding: PcmEncoding = PcmEncoding.SIGNED_16BIT,
    span: DecodeSpan = DecodeSpan.WHOLE,
    onFormat: (MediaFormat) -> Unit = {},
    onBuffer: (window: ByteBuffer, byteCount: Int, encoding: PcmEncoding, presentationTimeUs: Long) -> Boolean,
): PcmEncoding {
    val decode = DecodePass(extractor, codec, initialEncoding, span, onFormat, onBuffer)
    while (true) {
        currentCoroutineContext().ensureActive()
        if (decode.step()) return decode.encoding
    }
}

/**
 * The stretch of a file a decode covers, in the file's own time: a cue track's part of its image.
 * A null [endUs] runs to the end of the stream.
 */
data class DecodeSpan(val startUs: Long, val endUs: Long?) {

    val isWhole: Boolean get() = startUs == 0L && endUs == null

    fun cut(timeUs: Long, byteCount: Int, frameBytes: Int, sampleRate: Int): Cut? {
        val frames = byteCount / frameBytes
        val skipped = framesBetween(timeUs, startUs, sampleRate).coerceIn(0L, frames.toLong()).toInt()
        val bufferEnd = endUs ?: Long.MAX_VALUE
        val kept = framesBetween(maxOf(timeUs, startUs), bufferEnd, sampleRate)
            .coerceIn(0L, (frames - skipped).toLong()).toInt()
        if (kept == 0 && timeUs >= bufferEnd) return null
        return Cut(skipped * frameBytes, kept * frameBytes, maxOf(timeUs - startUs, 0L))
    }

    /** [offset] and [length] in bytes of the buffer; [timeUs] counted from the span's start. */
    data class Cut(val offset: Int, val length: Int, val timeUs: Long)

    companion object {
        val WHOLE = DecodeSpan(0L, null)

        fun of(cue: TrackCue?): DecodeSpan = cue?.let { DecodeSpan(it.startUs, it.endUs) } ?: WHOLE

        /** Counted between the nearest samples: buffer times are truncated, cue boundaries rounded. */
        private fun framesBetween(fromUs: Long, toUs: Long, sampleRate: Int): Long =
            if (toUs == Long.MAX_VALUE) Long.MAX_VALUE else sampleAt(toUs, sampleRate) - sampleAt(fromUs, sampleRate)

        private fun sampleAt(timeUs: Long, sampleRate: Int): Long =
            Math.floorDiv(timeUs * sampleRate + MICROS_PER_SECOND / 2, MICROS_PER_SECOND)
    }
}

private class DecodePass(
    private val extractor: MediaExtractor,
    private val codec: MediaCodec,
    var encoding: PcmEncoding,
    private val span: DecodeSpan,
    private val onFormat: (MediaFormat) -> Unit,
    private val onBuffer: (ByteBuffer, Int, PcmEncoding, Long) -> Boolean,
) {
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var idleWaits = 0
    private var channelCount = 0
    private var sampleRate = 0

    fun step(): Boolean {
        val fed = fillInput()
        val drained = drainOutput(waitIfIdle = !fed)
        if (drained == Drained.FINISHED) return true
        // Some decoders swallow the end-of-stream flag; the idle counter ends the loop.
        idleWaits = if (fed || drained == Drained.SOME) 0 else idleWaits + 1
        return inputDone && idleWaits >= MAX_IDLE_WAITS
    }

    private fun fillInput(): Boolean {
        var fed = false
        while (!inputDone) {
            val inputIndex = codec.dequeueInputBuffer(0)
            if (inputIndex < 0) break
            inputDone = queueSample(extractor, codec, inputIndex)
            fed = true
        }
        return fed
    }

    private fun drainOutput(waitIfIdle: Boolean): Drained {
        var drained = Drained.NONE
        while (true) {
            val timeoutUs = if (waitIfIdle && drained == Drained.NONE) WAIT_US else 0L
            val outputIndex = codec.dequeueOutputBuffer(info, timeoutUs)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> return drained

                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val output = codec.outputFormat
                    encoding = output.pcmEncoding()
                    channelCount = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    sampleRate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    onFormat(output)
                }

                outputIndex >= 0 && !consume(outputIndex) -> return Drained.FINISHED
            }
            drained = Drained.SOME
        }
    }

    private fun consume(outputIndex: Int): Boolean {
        val buffer = codec.getOutputBuffer(outputIndex)
        val keepGoing = buffer == null || info.size <= 0 || deliver(buffer)
        codec.releaseOutputBuffer(outputIndex, false)
        return keepGoing && info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0
    }

    private fun deliver(buffer: ByteBuffer): Boolean {
        if (span.isWhole) return onBuffer(buffer.pcmWindow(), info.size, encoding, info.presentationTimeUs)
        if (sampleRate == 0) {
            val output = codec.outputFormat
            channelCount = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            sampleRate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        }
        val frameBytes = encoding.bytesPerSample * channelCount.coerceAtLeast(1)
        val cut = span.cut(info.presentationTimeUs, info.size, frameBytes, sampleRate) ?: return false
        if (cut.length == 0) return true
        val window = buffer.pcmWindow()
        window.position(cut.offset)
        return onBuffer(window.slice().order(ByteOrder.LITTLE_ENDIAN), cut.length, encoding, cut.timeUs)
    }

    private enum class Drained { NONE, SOME, FINISHED }
}

/**
 * For a [span] the format both lambdas see states the span's length as its duration; [decodePcm] still needs the span.
 * A decoder that cannot honour [floatOutput] keeps its own encoding.
 */
suspend fun <T> withAudioDecoder(
    path: String,
    span: DecodeSpan = DecodeSpan.WHOLE,
    floatOutput: Boolean = false,
    accepts: (MediaFormat) -> Boolean = { true },
    block: suspend (extractor: MediaExtractor, codec: MediaCodec, format: MediaFormat) -> T,
): T? {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(path)
        val format = extractor.selectFirstAudioTrack()?.also { it.limitTo(span) }?.takeIf(accepts) ?: return null
        if (span.startUs > 0) extractor.seekTo(span.startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
        val codec = MediaCodec.createDecoderByType(mime)
        try {
            if (floatOutput) format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
            codec.configure(format, null, null, 0)
            codec.start()
            val result = block(extractor, codec, format)
            // stop() is legal only on a running codec; on the error path release() alone lets the failure through.
            codec.stop()
            return result
        } finally {
            codec.release()
        }
    } finally {
        extractor.release()
    }
}

private fun MediaFormat.limitTo(span: DecodeSpan) {
    if (span.isWhole || !containsKey(MediaFormat.KEY_DURATION)) return
    val endUs = span.endUs ?: getLong(MediaFormat.KEY_DURATION)
    setLong(MediaFormat.KEY_DURATION, (endUs - span.startUs).coerceAtLeast(0L))
}

fun MediaExtractor.selectFirstAudioTrack(): MediaFormat? {
    for (index in 0 until trackCount) {
        val format = getTrackFormat(index)
        if (format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
            selectTrack(index)
            return format
        }
    }
    return null
}

private fun queueSample(extractor: MediaExtractor, codec: MediaCodec, inputIndex: Int): Boolean {
    // Hand an index back even without a buffer, or the codec runs out of input and the decode never ends.
    val buffer = codec.getInputBuffer(inputIndex) ?: run {
        codec.queueInputBuffer(inputIndex, 0, 0, 0, 0)
        return false
    }
    val sampleSize = extractor.readSampleData(buffer, 0)
    if (sampleSize < 0) {
        codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        return true
    }
    codec.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
    extractor.advance()
    return false
}

private const val WAIT_US = 10_000L
private const val MICROS_PER_SECOND = 1_000_000L
private const val MAX_IDLE_WAITS = 50
