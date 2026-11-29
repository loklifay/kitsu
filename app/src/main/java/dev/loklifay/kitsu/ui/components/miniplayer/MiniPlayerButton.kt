package dev.loklifay.kitsu.ui.components.miniplayer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

enum class MiniPlayerButton(val id: String) {
    PREVIOUS("previous"),
    PLAY_PAUSE("play_pause"),
    NEXT("next"),
    FAVORITE("favorite"),
    ;

    companion object {
        fun fromId(id: String): MiniPlayerButton? = entries.firstOrNull { it.id == id }
    }
}

fun defaultMiniPlayerButtons(style: String): List<MiniPlayerButton> = when (style) {
    "minimal" -> listOf(MiniPlayerButton.PLAY_PAUSE)
    "extended" -> listOf(MiniPlayerButton.PREVIOUS, MiniPlayerButton.PLAY_PAUSE, MiniPlayerButton.NEXT)
    else -> listOf(MiniPlayerButton.PLAY_PAUSE, MiniPlayerButton.NEXT)
}

/** A stored value that is not a JSON array means the style's own set; `[]` is an intentionally empty bar. */
fun parseMiniPlayerButtons(json: String, style: String): List<MiniPlayerButton> {
    val stored = try {
        Json.parseToJsonElement(json) as? JsonArray
    } catch (_: IllegalArgumentException) {
        null
    } ?: return defaultMiniPlayerButtons(style)
    return stored.mapNotNull { (it as? JsonPrimitive)?.content?.let(MiniPlayerButton::fromId) }.distinct()
}

fun encodeMiniPlayerButtons(buttons: List<MiniPlayerButton>): String = Json.encodeToString(buttons.map { it.id })

fun miniPlayerButtonsEditorOrder(shown: List<MiniPlayerButton>): List<MiniPlayerButton> =
    shown + MiniPlayerButton.entries.filter { it !in shown }
