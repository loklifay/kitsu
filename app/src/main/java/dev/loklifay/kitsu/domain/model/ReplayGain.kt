package dev.loklifay.kitsu.domain.model

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

enum class ReplayGainMode(val key: String) {
    OFF("off"),
    TRACK("track"),
    ALBUM("album"),

    /** Album gain while a playback-order neighbour is from the same album, track gain otherwise. */
    AUTO("auto"),
    ;

    companion object {
        fun fromKey(key: String?): ReplayGainMode = entries.firstOrNull { it.key == key } ?: OFF
    }
}

/**
 * A track's gains in dB relative to the ReplayGain reference, and linear peaks: from the file's tags,
 * or from Kitsu's own measurement of a file that has none.
 */
data class ReplayGainValues(
    val trackGainDb: Float? = null,
    val trackPeak: Float? = null,
    val albumGainDb: Float? = null,
    val albumPeak: Float? = null,
) {
    val isEmpty: Boolean get() = trackGainDb == null && albumGainDb == null

    companion object {
        val NONE = ReplayGainValues()
    }
}

enum class ReplayGainSource { TAGS, MEASURED }

/**
 * What levelling trusts first. With [MEASUREMENT] every file is measured, tagged or not, and a file
 * plays at its tags only until its measurement is in: tags written by another tool may be wrong.
 */
enum class LoudnessSource(val key: String) {
    TAGS("tags"),
    MEASUREMENT("measurement"),
    ;

    companion object {
        fun fromKey(key: String?): LoudnessSource = entries.firstOrNull { it.key == key } ?: TAGS
    }
}

/**
 * A track's gain as the file-info sheet shows it; the loudness is known only for what Kitsu measured.
 * [measurementInTags]: the file's tags hold Kitsu's measurement, written by Kitsu or matching it anyway.
 */
data class TrackGainInfo(
    val values: ReplayGainValues,
    val source: ReplayGainSource,
    val trackLufs: Double? = null,
    val albumLufs: Double? = null,
    val measurementInTags: Boolean = false,
)

/** Two gains are one when they differ by no more than writing two decimals, or Opus's 1/256 dB steps, moves one. */
fun sameGain(first: Float?, second: Float?): Boolean =
    if (first == null || second == null) first == second else abs(first - second) < SAME_GAIN_DB

private const val SAME_GAIN_DB = 0.01f

data class ReplayGainSettings(
    val mode: ReplayGainMode = ReplayGainMode.OFF,
    val preampDb: Int = 0,
    /** For files with neither tags nor a measurement yet; never above 0 dB, since there is no peak. */
    val untaggedDb: Int = 0,
) {
    /**
     * The linear factor for a track. A positive gain is limited so the tagged peak stays at full scale,
     * and without a peak it is not applied at all: the clipping cannot be ruled out.
     */
    fun factorFor(tags: ReplayGainValues?, albumContext: Boolean): Float {
        if (mode == ReplayGainMode.OFF) return 1f
        val preferAlbum = mode == ReplayGainMode.ALBUM || (mode == ReplayGainMode.AUTO && albumContext)
        val known = tags ?: ReplayGainValues.NONE
        val gainDb: Float
        val peak: Float?
        when {
            preferAlbum && known.albumGainDb != null -> {
                gainDb = known.albumGainDb + preampDb
                peak = known.albumPeak ?: known.trackPeak
            }

            known.trackGainDb != null -> {
                gainDb = known.trackGainDb + preampDb
                peak = known.trackPeak
            }

            known.albumGainDb != null -> {
                gainDb = known.albumGainDb + preampDb
                peak = known.albumPeak
            }

            else -> {
                gainDb = minOf(untaggedDb, 0).toFloat()
                peak = null
            }
        }
        val factor = 10.0.pow(gainDb / DB_PER_DECADE).toFloat()
        if (factor <= 1f) return factor
        val ceiling = peak?.takeIf { it > 0f }?.let { 1f / it } ?: 1f
        return minOf(factor, maxOf(ceiling, 1f))
    }

    companion object {
        const val MIN_PREAMP_DB = -12
        const val MAX_PREAMP_DB = 12
        const val MIN_UNTAGGED_DB = -15
        private const val DB_PER_DECADE = 20.0
    }
}

/**
 * Reads the four ReplayGain values from tag fields keyed by name, case-insensitively.
 * Opus R128 gains are Q7.8 against −23 LUFS, so they gain the 5 dB that separates it from ReplayGain's −18.
 */
fun parseReplayGainTags(fields: Map<String, String>): ReplayGainValues {
    val byName = fields.mapKeys { it.key.lowercase() }
    fun gain(name: String) = byName[name]?.let(::parseGainDb)
    fun peak(name: String) = byName[name]?.let(::parsePeak)
    fun r128(name: String) = byName[name]?.trim()?.toIntOrNull()?.let { it / R128_Q78 + R128_TO_REPLAY_GAIN_DB }
    return ReplayGainValues(
        trackGainDb = gain("replaygain_track_gain") ?: r128("r128_track_gain"),
        trackPeak = peak("replaygain_track_peak"),
        albumGainDb = gain("replaygain_album_gain") ?: r128("r128_album_gain"),
        albumPeak = peak("replaygain_album_peak"),
    )
}

/** What Opus's `R128_*_GAIN` says for a ReplayGain gain: the inverse of the reading above, clamped to Q7.8. */
fun r128GainOf(gainDb: Float): Int = ((gainDb - R128_TO_REPLAY_GAIN_DB) * R128_Q78).roundToInt()
    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())

/** "−6.50 dB", "+3.2 dB", "-7,1 dB": a sign, a number with either decimal mark, and anything after. */
fun parseGainDb(value: String): Float? = GAIN_PATTERN.find(value.replace('−', '-'))
    ?.value?.replace(',', '.')?.toFloatOrNull()?.takeIf { it in -MAX_PLAUSIBLE_DB..MAX_PLAUSIBLE_DB }

fun parsePeak(value: String): Float? = GAIN_PATTERN.find(value)
    ?.value?.replace(',', '.')?.toFloatOrNull()?.takeIf { it > 0f && it < MAX_PLAUSIBLE_PEAK }

private val GAIN_PATTERN = Regex("""[-+]?\d+(?:[.,]\d+)?""")
private const val MAX_PLAUSIBLE_DB = 60f
private const val MAX_PLAUSIBLE_PEAK = 100f
private const val R128_Q78 = 256f
private const val R128_TO_REPLAY_GAIN_DB = 5f
