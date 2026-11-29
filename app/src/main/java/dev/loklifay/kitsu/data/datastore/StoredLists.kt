package dev.loklifay.kitsu.data.datastore

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * A list preference stored as a JSON array of strings. Null when unset, blank or unreadable; an unreadable
 * value is logged.
 */
fun decodeStringList(json: String?): List<String>? {
    if (json.isNullOrBlank()) return null
    return try {
        (Json.parseToJsonElement(json) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }
    } catch (e: IllegalArgumentException) {
        KitsuLog.w("StoredLists", "Unreadable list preference", e, category = ErrorCategory.GENERAL)
        null
    }
}

fun encodeStringList(values: List<String>): String = Json.encodeToString(values)
