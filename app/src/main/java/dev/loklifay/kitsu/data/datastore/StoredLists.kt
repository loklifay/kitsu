package dev.loklifay.kitsu.data.datastore

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

private val reportedUnreadable: MutableSet<String> = ConcurrentHashMap.newKeySet()

/** A JSON array of strings; null when unset, blank or unreadable. An unreadable value is logged once per process. */
fun decodeStringList(json: String?): List<String>? {
    if (json.isNullOrBlank()) return null
    return try {
        (Json.parseToJsonElement(json) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }
    } catch (e: IllegalArgumentException) {
        if (reportedUnreadable.add(json)) {
            KitsuLog.w("StoredLists", "Unreadable list preference", e, category = ErrorCategory.GENERAL)
        }
        null
    }
}

/** [decodeStringList] for ids that [byId] knows, in order. Unknown ids and repeats are dropped. */
fun <T : Any> decodeIdList(json: String, byId: (String) -> T?): List<T>? =
    decodeStringList(json)?.mapNotNull(byId)?.distinct()

fun encodeStringList(values: List<String>): String = Json.encodeToString(values)
