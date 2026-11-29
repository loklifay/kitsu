package dev.loklifay.kitsu.domain.service

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import dev.loklifay.kitsu.data.local.dao.TrackSilenceDao
import dev.loklifay.kitsu.data.local.entity.TrackSilenceEntity
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.DecodeSpan
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.PcmEncoding
import dev.loklifay.kitsu.util.decodePcm
import dev.loklifay.kitsu.util.withAudioDecoder
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Leading and trailing silence of a track, stored in [TrackSilenceEntity] for skip-silence. */
@Singleton
class SilenceDetectorService @Inject constructor(private val trackSilenceDao: TrackSilenceDao) {

    /**
     * @param onLeadingSilence Hears [SilenceInfo.silenceStartMs] as soon as the head is decoded: the
     *   tail takes far longer, and the start of the track is already playing.
     */
    // MediaCodec throws unchecked on malformed input; a failed analysis is simply skipped.
    @Suppress("TooGenericExceptionCaught")
    suspend fun analyze(
        filePath: String,
        thresholdDb: Int,
        span: DecodeSpan = DecodeSpan.WHOLE,
        onLeadingSilence: (Long) -> Unit = {},
    ): SilenceInfo? = withContext(Dispatchers.IO) {
        try {
            analyzeInternal(filePath, dbToAmplitude(thresholdDb.toFloat()), span, onLeadingSilence)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KitsuLog.e(TAG, "Failed to analyze silence for: $filePath", e, category = ErrorCategory.PLAYBACK)
            null
        }
    }

    /**
     * @param thresholdDb stored with the boundaries, which hold only at this threshold.
     * @param span a cue track's part of its image; the boundaries are counted from its start.
     */
    suspend fun analyzeAndSave(
        trackId: Long,
        filePath: String,
        thresholdDb: Int,
        span: DecodeSpan = DecodeSpan.WHOLE,
        onLeadingSilence: (Long) -> Unit = {},
    ): TrackSilenceEntity? {
        val info = analyze(filePath, thresholdDb, span, onLeadingSilence) ?: return null
        withContext(Dispatchers.IO) {
            trackSilenceDao.save(trackId, info.silenceStartMs, info.silenceEndMs, thresholdDb)
        }
        return TrackSilenceEntity(trackId, info.silenceStartMs, info.silenceEndMs, thresholdDb)
    }

    private suspend fun analyzeInternal(
        filePath: String,
        thresholdAmplitude: Float,
        span: DecodeSpan,
        onLeadingSilence: (Long) -> Unit,
    ): SilenceInfo? = withAudioDecoder(
        filePath,
        span,
        accepts = { it.getLong(MediaFormat.KEY_DURATION) / MICROS_PER_MILLI >= MIN_TRACK_DURATION_MS },
    ) { extractor, codec, format ->
        val durationUs = format.getLong(MediaFormat.KEY_DURATION)
        val durationMs = durationUs / MICROS_PER_MILLI

        val (leadingBoundaryMs, encoding) = findLeadingSilenceEnd(extractor, codec, thresholdAmplitude, span)
        val silenceStartMs = if (leadingBoundaryMs > MINIMUM_SILENCE_MS) leadingBoundaryMs else 0L
        onLeadingSilence(silenceStartMs)

        codec.flush()
        val seekPositionUs = maxOf(0L, durationUs - MAX_ANALYZE_MS * MICROS_PER_MILLI)
        extractor.seekTo(span.startUs + seekPositionUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

        val lastContentMs = findLastContent(extractor, codec, thresholdAmplitude, encoding, span)
        val trailingSilenceMs = durationMs - lastContentMs
        SilenceInfo(
            silenceStartMs = silenceStartMs,
            // Where trailing silence begins, not its length; durationMs means no trim.
            silenceEndMs = if (lastContentMs in 1 until durationMs && trailingSilenceMs > MINIMUM_SILENCE_MS) {
                lastContentMs
            } else {
                durationMs
            },
            totalDurationMs = durationMs,
        )
    }

    /** Position where content begins, capped at [MAX_ANALYZE_MS]; also the encoding a flushed decoder omits. */
    private suspend fun findLeadingSilenceEnd(
        extractor: MediaExtractor,
        codec: MediaCodec,
        thresholdAmplitude: Float,
        span: DecodeSpan,
    ): Pair<Long, PcmEncoding> {
        var boundaryMs = 0L
        val encoding = decodePcm(extractor, codec, span = span) { window, byteCount, encoding, presentationTimeUs ->
            val positionMs = presentationTimeUs / MICROS_PER_MILLI
            if (positionMs > MAX_ANALYZE_MS) return@decodePcm false
            boundaryMs = positionMs
            isBufferSilent(window, byteCount, encoding, thresholdAmplitude)
        }
        return boundaryMs to encoding
    }

    /** Position of the last non-silent sample; scans the already seeked tail window to the end of the stream. */
    private suspend fun findLastContent(
        extractor: MediaExtractor,
        codec: MediaCodec,
        thresholdAmplitude: Float,
        encoding: PcmEncoding,
        span: DecodeSpan,
    ): Long {
        var lastContentMs = 0L
        decodePcm(extractor, codec, encoding, span) { window, byteCount, bufferEncoding, timeUs ->
            if (!isBufferSilent(window, byteCount, bufferEncoding, thresholdAmplitude)) {
                lastContentMs = timeUs / MICROS_PER_MILLI
            }
            true
        }
        return lastContentMs
    }

    private fun isBufferSilent(
        window: ByteBuffer,
        size: Int,
        encoding: PcmEncoding,
        thresholdAmplitude: Float,
    ): Boolean {
        val sampleCount = encoding.sampleCount(minOf(size, window.capacity()))
        if (sampleCount == 0) return true

        for (i in 0 until sampleCount) {
            if (abs(encoding.sampleAt(window, i)) > thresholdAmplitude) return false
        }
        return true
    }

    private fun dbToAmplitude(db: Float): Float = Math.pow(DECIBEL_BASE, db.toDouble() / DECIBEL_DIVISOR).toFloat()

    companion object {
        private const val TAG = "SilenceDetector"
        private const val MICROS_PER_MILLI = 1000L

        /** amplitude = 10^(dB/20), the standard decibel-to-linear conversion. */
        private const val DECIBEL_BASE = 10.0
        private const val DECIBEL_DIVISOR = 20.0
        private const val MAX_ANALYZE_MS = 30_000L // Analyze up to 30s from each end
        private const val MINIMUM_SILENCE_MS = 100L
        private const val MIN_TRACK_DURATION_MS = 5_000L
    }
}

/** Silence analysis of a track: where content begins and where trailing silence begins, in ms from the start. */
data class SilenceInfo(val silenceStartMs: Long, val silenceEndMs: Long, val totalDurationMs: Long)
