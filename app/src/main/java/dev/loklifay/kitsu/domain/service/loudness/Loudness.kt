package dev.loklifay.kitsu.domain.service.loudness

/** A decoded file's blocks above the absolute gate and its sample peak. */
class LoudnessMeasurement(val histogram: LoudnessHistogram, val peak: Float) {
    val integratedLufs: Double? = histogram.integratedLufs()
}

/** A loudness and the peak that limits how far a gain may lift it. */
data class MeasuredLoudness(val lufs: Double, val peak: Float?) {
    /** ReplayGain 2.0 puts its reference at −18 LUFS: a track measured there plays at 0 dB. */
    val replayGainDb: Float get() = (REPLAY_GAIN_REFERENCE_LUFS - lufs).toFloat()

    private companion object {
        const val REPLAY_GAIN_REFERENCE_LUFS = -18.0
    }
}

/**
 * One track of an album as its album gain sees it. [tagged] means its tags speak for it, so it need not
 * be measured; [histogram] is null for one not measured or that could not be.
 */
class AlbumTrackLoudness(
    val tagged: Boolean,
    val measured: Boolean,
    val histogram: LoudnessHistogram?,
    val peak: Float?,
)

/**
 * The album's loudness over its measured tracks, gated as one programme. Null while a track is neither tagged
 * nor measured, so a partial album never yields a gain that would move.
 */
fun albumLoudness(tracks: List<AlbumTrackLoudness>): MeasuredLoudness? {
    if (tracks.any { !it.tagged && !it.measured }) return null
    val measured = tracks.filter { it.histogram != null }
    val histogram = measured.mapNotNull { it.histogram }.reduceOrNull(LoudnessHistogram::plus) ?: return null
    val lufs = histogram.integratedLufs() ?: return null
    return MeasuredLoudness(lufs, measured.mapNotNull { it.peak }.maxOrNull())
}
