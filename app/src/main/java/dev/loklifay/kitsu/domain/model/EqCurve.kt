package dev.loklifay.kitsu.domain.model

import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A shareable sound: both EQ curves and channel settings, without the device-bound address, speed or A/V offset. */
@Serializable
data class EqCurve(
    val name: String = "",
    val eqMode: String = GRAPHIC_MODE,
    val bandLevels: List<Int> = emptyList(),
    val parametricBands: List<ParametricBand> = emptyList(),
    val mono: Boolean = false,
    val balance: Int = 0,
    val outputGain: Int = FULL_GAIN,
    /** A [CrossfeedPreset] key; a file without it reads as off. */
    val crossfeed: String = CrossfeedPreset.OFF.key,
    /** `@Required` so unrelated JSON such as `{}` is refused instead of decoding into a flat curve. */
    @Required
    val version: Int = FORMAT_VERSION,
) {
    companion object {
        const val FORMAT_VERSION = 1
        const val GRAPHIC_MODE = "graphic"
        const val FULL_GAIN = 100
    }
}

fun encodeEqCurve(curve: EqCurve): String = curveJson.encodeToString(curve)

/** Null for anything that is not a curve this build understands, including plain unreadable text. */
fun decodeEqCurve(text: String): EqCurve? = try {
    curveJson.decodeFromString<EqCurve>(text).takeIf { it.version <= EqCurve.FORMAT_VERSION }
} catch (_: IllegalArgumentException) {
    null
}

private val curveJson = Json {
    ignoreUnknownKeys = true
    prettyPrint = true
}
