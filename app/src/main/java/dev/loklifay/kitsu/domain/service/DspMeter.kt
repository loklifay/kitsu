package dev.loklifay.kitsu.domain.service

import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the main player's processing does to the current stream, for the signal-path sheet. Written per
 * buffer from the audio thread, read by polling; counts restart with each stream.
 */
@Singleton
class DspMeter @Inject constructor() {

    @Volatile
    var mediaId: String? = null
        private set

    /** Whether the frames go through the filters at all, or are copied as they came. */
    @Volatile
    var filtering: Boolean = false
        private set

    /** Whether the output is rounded to 16 bits under dither, which untouched samples on that grid skip. */
    @Volatile
    var dithering: Boolean = false
        private set

    /** Whether that dither shapes its noise: asked for, and the stream's rate has a filter. */
    @Volatile
    var noiseShaping: Boolean = false
        private set

    /** The ReplayGain the stream is played at, in dB; 0 when it is off or has nothing to apply. */
    @Volatile
    var replayGainDb: Float = 0f
        private set

    @Volatile
    var limiterEngagements: Int = 0
        private set

    /** Those of [limiterEngagements] set off by a peak between samples, which the samples alone hid. */
    @Volatile
    var limiterBetweenSamples: Int = 0
        private set

    /** The deepest the limiter pulled the level down, in dB (negative), 0 when it never acted. */
    @Volatile
    var limiterDeepestDb: Float = 0f
        private set

    /** How late the limiter's look-ahead makes the audio, in milliseconds, at the stream's rate. */
    @Volatile
    var limiterLatencyMs: Float = 0f
        private set

    fun startStream(mediaId: String?) {
        this.mediaId = mediaId
        limiterEngagements = 0
        limiterBetweenSamples = 0
        limiterDeepestDb = 0f
    }

    fun update(filtering: Boolean, dithering: Boolean, noiseShaping: Boolean, replayGainDb: Float) {
        this.filtering = filtering
        this.dithering = dithering
        this.noiseShaping = noiseShaping
        this.replayGainDb = replayGainDb
    }

    fun updateLimiter(engagements: Int, betweenSamples: Int, deepestDb: Float, latencyMs: Float) {
        limiterEngagements = engagements
        limiterBetweenSamples = betweenSamples
        limiterDeepestDb = deepestDb
        limiterLatencyMs = latencyMs
    }
}
