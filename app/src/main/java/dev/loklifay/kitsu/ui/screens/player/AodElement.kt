package dev.loklifay.kitsu.ui.screens.player

import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** Declaration order is the default layout. */
enum class AodElement(val id: String) {
    COVER("cover"),
    CLOCK("clock"),
    TRACK("track"),
    PROGRESS("progress"),
    CONTROLS("controls"),
    VISUALIZER("visualizer"),
    DATE("date"),
    NEXT("next"),
    ;

    companion object {
        fun fromId(id: String): AodElement? = entries.firstOrNull { it.id == id }
    }
}

/** The stored layout, with unmentioned elements in default order and no duplicates. */
fun parseAodOrder(orderJson: String): List<AodElement> {
    val stored = try {
        (Json.parseToJsonElement(orderJson) as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.let(AodElement::fromId) }
            .orEmpty()
            .distinct()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
    // An element missing from a saved order is appended at the end.
    return stored + AodElement.entries.filter { it !in stored }
}

fun encodeAodOrder(order: List<AodElement>): String = Json.encodeToString(JsonArray(order.map { JsonPrimitive(it.id) }))

fun AppearancePreferences.showsAodElement(element: AodElement): Boolean = when (element) {
    AodElement.COVER -> aodShowCover
    AodElement.CLOCK -> aodShowClock
    AodElement.TRACK -> aodShowTrack
    AodElement.PROGRESS -> aodShowProgress
    AodElement.CONTROLS -> aodShowControls
    AodElement.VISUALIZER -> aodShowVisualizer
    AodElement.DATE -> aodShowDate
    AodElement.NEXT -> aodShowNext
}

enum class AodExitGesture(val key: String) {
    TAP("tap"),
    DOUBLE_TAP("double_tap"),
    SWIPE_UP("swipe_up"),
    ;

    companion object {
        fun fromKey(key: String): AodExitGesture = entries.firstOrNull { it.key == key } ?: TAP
    }
}
