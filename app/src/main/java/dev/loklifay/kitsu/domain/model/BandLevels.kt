package dev.loklifay.kitsu.domain.model

import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/** A graphic curve as stored in `customBandLevels`: a JSON array of millibels. */
fun encodeBandLevels(levels: List<Int>): String = levels.joinToString(",", "[", "]")

/** Null for an unreadable curve, logged since the caller then plays a flat one. */
fun decodeBandLevels(json: String): List<Int>? = try {
    (Json.parseToJsonElement(json) as? JsonArray)?.map { it.jsonPrimitive.int }
} catch (e: IllegalArgumentException) {
    KitsuLog.w("BandLevels", "Unreadable equalizer curve", e, category = ErrorCategory.PLAYBACK)
    null
}
