@file:OptIn(UnstableApi::class)

package dev.loklifay.kitsu.service.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.local.entity.TrackSilenceEntity
import dev.loklifay.kitsu.service.MediaItemMapper.cue

/** Which edges of a track lose their silence; [key] is the value the preference stores. */
enum class SilenceSkipMode(val key: String, val trimsStart: Boolean, val trimsEnd: Boolean) {
    OFF("off", trimsStart = false, trimsEnd = false),
    START("start", trimsStart = true, trimsEnd = false),
    END("end", trimsStart = false, trimsEnd = true),
    BOTH("both", trimsStart = true, trimsEnd = true),
    ;

    companion object {
        fun fromKey(key: String): SilenceSkipMode = entries.firstOrNull { it.key == key } ?: OFF
    }
}

data class SilenceSkipSettings(val mode: SilenceSkipMode, val thresholdDb: Int) {

    companion object {
        val OFF = SilenceSkipSettings(SilenceSkipMode.OFF, PlaybackPreferences().silenceThreshold)

        fun of(preferences: PlaybackPreferences) =
            SilenceSkipSettings(SilenceSkipMode.fromKey(preferences.skipSilence), preferences.silenceThreshold)
    }
}

/**
 * Where a track's sound starts and ends, null for an edge with nothing worth trimming. Only a plausibly
 * small trim is kept, so a mis-detection never cuts a track short. [edgeSilence] is null when never measured.
 */
data class SilenceTrim(val contentStartMs: Long?, val contentEndMs: Long?, val edgeSilence: EdgeSilence? = null) {

    /** Silence found before the first sound and after the last, under 100 ms counted as none. */
    data class EdgeSilence(val leadingMs: Long, val trailingMs: Long)

    companion object {
        /** Nothing to trim, also what a file that cannot be analysed gets. */
        val NONE = SilenceTrim(contentStartMs = null, contentEndMs = null)

        /** The most silence either edge may lose; a boundary implying more is a mis-detection. */
        const val MAX_TRIM_MS = 30_000L

        fun of(silence: TrackSilenceEntity, durationMs: Long) = SilenceTrim(
            contentStartMs = contentStartOf(silence.silenceStartMs),
            contentEndMs = silence.silenceEndMs.takeIf { durationMs - it in 1..MAX_TRIM_MS },
            edgeSilence = EdgeSilence(
                leadingMs = silence.silenceStartMs,
                trailingMs = (durationMs - silence.silenceEndMs).coerceAtLeast(0L),
            ),
        )

        fun contentStartOf(silenceStartMs: Long): Long? = silenceStartMs.takeIf { it in 1..MAX_TRIM_MS }

        /**
         * Re-analyse when never analysed, analysed at another threshold, or when the stored end is
         * implausible (a silence duration stored where a position belongs).
         */
        fun needsAnalysis(silence: TrackSilenceEntity?, durationMs: Long, thresholdDb: Int): Boolean =
            silence == null ||
                silence.thresholdDb != thresholdDb ||
                durationMs - silence.silenceEndMs > MAX_TRIM_MS
    }
}

/**
 * This item ending [endMs] into its track, or where the track itself ends for null: the end of the
 * file, or of a cue track's stretch of the image. The same instance when that is already so.
 */
fun MediaItem.endingAt(endMs: Long?): MediaItem {
    val cue = cue()
    val startUs = cue?.startUs ?: 0L
    val end = endMs?.let { startUs + Util.msToUs(it) } ?: cue?.endUs ?: C.TIME_END_OF_SOURCE
    if (clippingConfiguration.startPositionUs == startUs && clippingConfiguration.endPositionUs == end) return this
    val clipping = if (startUs == 0L && end == C.TIME_END_OF_SOURCE) {
        MediaItem.ClippingConfiguration.UNSET
    } else {
        MediaItem.ClippingConfiguration.Builder().setStartPositionUs(startUs).setEndPositionUs(end).build()
    }
    return buildUpon().setClippingConfiguration(clipping).build()
}
