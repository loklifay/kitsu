package dev.loklifay.kitsu.domain.service.loudness

import android.media.MediaFormat
import dev.loklifay.kitsu.util.DecodeSpan
import dev.loklifay.kitsu.util.decodePcm
import dev.loklifay.kitsu.util.withAudioDecoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodes a file, or a cue track's span of it, through [LoudnessMeter]; the decoder decides rate and channels.
 * Floats, as playback decodes: a lossy file's peak above full scale is what the gain has to stay clear of.
 */
@Singleton
class LoudnessAnalyzer @Inject constructor() {

    /** Null for a file with no audio track the platform can decode; decoder failures are thrown. */
    suspend fun measure(path: String, span: DecodeSpan = DecodeSpan.WHOLE): LoudnessMeasurement? =
        withContext(Dispatchers.IO) {
            withAudioDecoder(path, span, floatOutput = true) { extractor, codec, trackFormat ->
                val meters = mutableListOf<LoudnessMeter>()
                var meter: LoudnessMeter? = null
                decodePcm(
                    extractor,
                    codec,
                    span = span,
                    onFormat = { output -> meter = LoudnessMeter(output.sampleRate(), output.channelCount()) },
                ) { window, byteCount, encoding, _ ->
                    val current = meter ?: LoudnessMeter(trackFormat.sampleRate(), trackFormat.channelCount())
                    if (current !== meters.lastOrNull()) meters += current
                    meter = current
                    val samples = encoding.sampleCount(minOf(byteCount, window.capacity()))
                    for (index in 0 until samples) current.add(encoding.sampleAt(window, index))
                    true
                }
                // A format that changes mid-stream starts a new meter; the blocks of both still count.
                meters.takeIf { it.isNotEmpty() }?.let { used ->
                    val histogram = used.map { it.histogram }.reduce(LoudnessHistogram::plus)
                    LoudnessMeasurement(histogram, used.maxOf { it.peak })
                }
            }
        }

    private fun MediaFormat.sampleRate(): Int = getInteger(MediaFormat.KEY_SAMPLE_RATE)

    private fun MediaFormat.channelCount(): Int = getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
}
