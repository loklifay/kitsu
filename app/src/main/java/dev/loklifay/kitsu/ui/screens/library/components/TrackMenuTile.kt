package dev.loklifay.kitsu.ui.screens.library.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.settings.components.ReorderableToggleList
import dev.loklifay.kitsu.ui.screens.settings.components.ToggleRow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** An action the track menu can raise into its row of tiles; the rest stay rows below them. */
enum class TrackMenuTile(
    val id: String,
    val action: TrackAction,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val icon: Int,
) {
    PLAY_NEXT("play_next", TrackAction.PlayNext, R.string.action_play_next, Lucide.drawable.lucide_ic_skip_forward),
    ADD_TO_QUEUE(
        "add_to_queue",
        TrackAction.AddToQueue,
        R.string.action_add_to_queue,
        Lucide.drawable.lucide_ic_list_music,
    ),
    FAVORITE("favorite", TrackAction.ToggleFavorite, R.string.action_favorite, Lucide.drawable.lucide_ic_heart),
    SHARE("share", TrackAction.Share, R.string.action_share, Lucide.drawable.lucide_ic_share_2),
    ADD_TO_PLAYLIST(
        "add_to_playlist",
        TrackAction.AddToPlaylist,
        R.string.action_add_to_playlist,
        Lucide.drawable.lucide_ic_list_plus,
    ),
    GO_TO_ARTIST("go_to_artist", TrackAction.GoToArtist, R.string.action_go_to_artist, Lucide.drawable.lucide_ic_user),
    GO_TO_ALBUM("go_to_album", TrackAction.GoToAlbum, R.string.action_go_to_album, Lucide.drawable.lucide_ic_disc_3),
    EDIT_TAGS("edit_tags", TrackAction.EditTags, R.string.action_edit_tags, Lucide.drawable.lucide_ic_pencil),
    FILE_INFO("file_info", TrackAction.FileInfo, R.string.action_file_info, Lucide.drawable.lucide_ic_info),
    ;

    companion object {
        fun fromId(id: String): TrackMenuTile? = entries.firstOrNull { it.id == id }
    }
}

const val MAX_TRACK_MENU_TILES = 4

val DEFAULT_TRACK_MENU_TILES = listOf(
    TrackMenuTile.PLAY_NEXT,
    TrackMenuTile.ADD_TO_QUEUE,
    TrackMenuTile.FAVORITE,
    TrackMenuTile.SHARE,
)

/** The tiles as stored; anything that is not a JSON array means the default, `[]` is no tiles on purpose. */
fun parseTrackMenuTiles(json: String): List<TrackMenuTile> {
    val stored = try {
        Json.parseToJsonElement(json) as? JsonArray
    } catch (_: IllegalArgumentException) {
        null
    } ?: return DEFAULT_TRACK_MENU_TILES
    return stored
        .mapNotNull { (it as? JsonPrimitive)?.content?.let(TrackMenuTile::fromId) }
        .distinct()
        .take(MAX_TRACK_MENU_TILES)
}

fun encodeTrackMenuTiles(tiles: List<TrackMenuTile>): String = Json.encodeToString(tiles.map { it.id })

/** The tiles after switching [tile], or null when that would take them past [MAX_TRACK_MENU_TILES]. */
fun trackMenuTilesAfterToggle(shown: List<TrackMenuTile>, tile: TrackMenuTile): List<TrackMenuTile>? = when {
    tile in shown -> shown - tile
    shown.size >= MAX_TRACK_MENU_TILES -> null
    else -> shown + tile
}

/** Every tile for the editor: the shown ones in their order, the rest after them. */
fun trackMenuTilesEditorOrder(shown: List<TrackMenuTile>): List<TrackMenuTile> =
    shown + TrackMenuTile.entries.filter { it !in shown }

/** The tiles, one by one: the eye puts one in the menu's top row, the handle moves it along. */
@Composable
fun TrackMenuTilesEditor(tilesJson: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val shown = parseTrackMenuTiles(tilesJson)
    val limitWarning = stringResource(R.string.track_menu_tiles_limit, MAX_TRACK_MENU_TILES)
    ReorderableToggleList(
        rows = trackMenuTilesEditorOrder(shown).map { tile ->
            ToggleRow(
                id = tile.id,
                label = stringResource(tile.labelRes),
                visible = tile in shown,
                icon = lucide(tile.icon),
            )
        },
        onOrderChange = { ids ->
            onChange(encodeTrackMenuTiles(ids.mapNotNull(TrackMenuTile::fromId).filter { it in shown }))
        },
        onToggleVisible = { id ->
            val tile = TrackMenuTile.fromId(id) ?: return@ReorderableToggleList
            val next = trackMenuTilesAfterToggle(shown, tile)
            if (next == null) ToastManager.warning(limitWarning) else onChange(encodeTrackMenuTiles(next))
        },
        modifier = modifier,
    )
}
