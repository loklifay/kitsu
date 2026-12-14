package dev.loklifay.kitsu.ui.screens.player

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

enum class PlayerBarAction(val id: String) {
    FAVORITE("favorite"),
    LYRICS("lyrics"),
    QUEUE("queue"),
    SLEEP_TIMER("sleep_timer"),
    BOOKMARKS("bookmarks"),
    SPEED("speed"),
    ADD_TO_PLAYLIST("add_to_playlist"),
    EQUALIZER("equalizer"),
    SHARE("share"),
    AOD("aod"),
    ARTWORK("artwork"),
    FILE_INFO("file_info"),
    TRIM("trim"),

    /** Opens every action the bar does not carry, as tiles. */
    MORE("more"),
    ;

    companion object {
        fun fromId(id: String): PlayerBarAction? = entries.firstOrNull { it.id == id }
    }
}

/** Badges are the timer's minutes or tracks and the speed, already formatted. */
@Immutable
data class PlayerBarState(
    val isFavorite: Boolean = false,
    val sleepTimerActive: Boolean = false,
    val speedChanged: Boolean = false,
    val hasBookmarks: Boolean = false,
    val hasArtwork: Boolean = false,
    val canTrim: Boolean = false,
    /** False for a cue track, whose file is the whole image. */
    val canShare: Boolean = false,
    /** False for a stream or an externally opened file, which have no row to favour, mark or list. */
    val inLibrary: Boolean = true,
    val lyricsOpen: Boolean = false,
    val timerBadge: String? = null,
    val speedBadge: String? = null,
)

/** A button with nothing to act on stays dimmed in place so the bar does not shift between tracks. */
fun PlayerBarAction.isEnabled(state: PlayerBarState): Boolean = when (this) {
    PlayerBarAction.ARTWORK -> state.hasArtwork
    PlayerBarAction.TRIM -> state.canTrim
    PlayerBarAction.SHARE -> state.canShare
    PlayerBarAction.FAVORITE, PlayerBarAction.BOOKMARKS, PlayerBarAction.ADD_TO_PLAYLIST -> state.inLibrary
    else -> true
}

/** More icons do not fit an upright phone with large controls. */
const val MAX_PLAYER_BAR_ACTIONS = 6

val DEFAULT_PLAYER_BAR_ACTIONS = listOf(
    PlayerBarAction.FAVORITE,
    PlayerBarAction.LYRICS,
    PlayerBarAction.QUEUE,
    PlayerBarAction.SLEEP_TIMER,
    PlayerBarAction.BOOKMARKS,
)

/** A stored value that is not a JSON array means the default; `[]` is an intentionally empty bar. */
fun parsePlayerBar(json: String): List<PlayerBarAction> {
    val stored = try {
        Json.parseToJsonElement(json) as? JsonArray
    } catch (_: IllegalArgumentException) {
        null
    } ?: return DEFAULT_PLAYER_BAR_ACTIONS
    return stored
        .mapNotNull { (it as? JsonPrimitive)?.content?.let(PlayerBarAction::fromId) }
        .distinct()
        .take(MAX_PLAYER_BAR_ACTIONS)
}

fun encodePlayerBar(actions: List<PlayerBarAction>): String = Json.encodeToString(actions.map { it.id })

/** The bar after switching [action], or null when that would take it past [MAX_PLAYER_BAR_ACTIONS]. */
fun playerBarAfterToggle(shown: List<PlayerBarAction>, action: PlayerBarAction): List<PlayerBarAction>? = when {
    action in shown -> shown - action
    shown.size >= MAX_PLAYER_BAR_ACTIONS -> null
    else -> shown + action
}

fun playerBarEditorOrder(shown: List<PlayerBarAction>): List<PlayerBarAction> =
    shown + PlayerBarAction.entries.filter { it !in shown }

fun playerMoreActions(shown: List<PlayerBarAction>): List<PlayerBarAction> =
    PlayerBarAction.entries.filter { it !in shown && it != PlayerBarAction.MORE }

/** The player's own tiles at the top of its ⋮ menu, which the menu's rows then leave out. */
val PLAYER_MENU_TILES = listOf(
    PlayerBarAction.SLEEP_TIMER,
    PlayerBarAction.SPEED,
    PlayerBarAction.LYRICS,
    PlayerBarAction.EQUALIZER,
)

/** Rows the track menu already has, so the player does not duplicate them. */
private val TRACK_MENU_ROWS = setOf(PlayerBarAction.ADD_TO_PLAYLIST, PlayerBarAction.FILE_INFO, PlayerBarAction.TRIM)

/** The ⋮ menu's own rows: every bar action that is neither on the bar, nor a tile, nor a track-menu row. */
fun playerMenuRows(shown: List<PlayerBarAction>): List<PlayerBarAction> =
    playerMoreActions(shown).filter { it !in PLAYER_MENU_TILES && it !in TRACK_MENU_ROWS }
