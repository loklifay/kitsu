package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.composersOf
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.QuickAction
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import dev.loklifay.kitsu.util.formatDuration

/**
 * The menu of one track. Its tiles are the user's choice (Appearance → track menu tiles); an action
 * raised into a tile leaves the rows below, and the destructive ones always close the sheet.
 */
@Composable
fun TrackContextMenu(
    track: Track,
    handler: TrackActionHandler,
    onDismiss: () -> Unit,
    /** In a playlist the destructive action removes the entry, not the file. */
    removeFromPlaylist: Boolean = false,
    /** Entries belonging to the screen rather than the track; the player puts its AOD mode here. */
    screenActions: (@Composable ColumnScope.() -> Unit)? = null,
    /** Replaces the track's own tiles; the player offers what belongs to the playing track instead. */
    quickActions: List<QuickAction>? = null,
    trackActionsViewModel: TrackActionsViewModel = hiltViewModel(),
) {
    // The caller's track is a snapshot, and the favourite changes while the menu is open.
    val row by remember(track.id) { trackActionsViewModel.observeRow(track.id) }.collectAsStateWithLifecycle(null)
    val current = track.withFlagsOf(row)
    // Every action but the favourite then closes the menu; the favourite toggles in place and glows.
    val onAction: (TrackAction) -> Unit = { action ->
        handler(current, action)
        if (action != TrackAction.ToggleFavorite) onDismiss()
    }
    val storedTiles by trackActionsViewModel.menuTiles.collectAsStateWithLifecycle()
    val tiles = if (quickActions == null) storedTiles else emptyList()
    // With the stored tiles, every action that is not a tile becomes a row; with the caller's own
    // quick actions, only [ROW_ONLY_TILES] do.
    val asRows = remember(tiles, quickActions == null) {
        if (quickActions == null) TrackMenuTile.entries.toSet() - tiles.toSet() else ROW_ONLY_TILES
    }
    val offered = { action: TrackAction -> handler.offers(current, action, removeFromPlaylist) }

    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(
                title = current.title,
                subtitle = "${artistLabel(current.artist)} • ${current.duration.formatDuration()}",
            ) { TrackArtwork(current) }
        },
        quickActions = quickActions ?: tiles.map { tile -> trackTile(tile, current, handler, onAction) },
    ) {
        if (screenActions != null) ActionGroup(content = screenActions)

        PlayGroup(asRows, offered, onAction)
        GoToGroup(current, asRows, offered, onAction)
        ToolsGroup(current, asRows, offered, onAction)

        val hide = offered(TrackAction.Hide)
        val libraryHide = offered(TrackAction.ToggleLibraryHidden)
        val delete = offered(TrackAction.Delete)
        if (hide || libraryHide || delete) {
            ActionGroup {
                if (libraryHide) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_library_big),
                        stringResource(
                            if (current.hiddenFromLibrary) {
                                R.string.action_return_to_library
                            } else {
                                R.string.action_hide_from_library
                            },
                        ),
                        onClick = { onAction(TrackAction.ToggleLibraryHidden) },
                    )
                }
                if (hide) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_eye_off),
                        stringResource(R.string.action_hide),
                        onClick = { onAction(TrackAction.Hide) },
                    )
                }
                if (delete) {
                    ActionRow(
                        icon = if (removeFromPlaylist) {
                            lucide(Lucide.drawable.lucide_ic_list_x)
                        } else {
                            lucide(Lucide.drawable.lucide_ic_trash_2)
                        },
                        label = stringResource(
                            if (removeFromPlaylist) R.string.playlist_remove_track else R.string.action_delete,
                        ),
                        destructive = true,
                        onClick = { onAction(TrackAction.Delete) },
                    )
                }
            }
        }
    }
}

/** Takes the flags a menu can toggle from [row] when it is this track's. */
internal fun Track.withFlagsOf(row: Track?): Track = if (row?.id == id) {
    copy(isFavorite = row.isFavorite, hiddenFromLibrary = row.hiddenFromLibrary)
} else {
    this
}

/** The tiles that stay rows when the caller supplies its own quick actions. */
private val ROW_ONLY_TILES = setOf(
    TrackMenuTile.ADD_TO_PLAYLIST,
    TrackMenuTile.GO_TO_ARTIST,
    TrackMenuTile.GO_TO_ALBUM,
    TrackMenuTile.EDIT_TAGS,
    TrackMenuTile.FILE_INFO,
)

@Composable
private fun trackTile(
    tile: TrackMenuTile,
    track: Track,
    handler: TrackActionHandler,
    onAction: (TrackAction) -> Unit,
): QuickAction {
    val favorite = tile == TrackMenuTile.FAVORITE && track.isFavorite
    return QuickAction(
        icon = if (favorite) lucideFilled(tile.icon) else lucide(tile.icon),
        label = stringResource(if (favorite) R.string.player_remove_favorite else tile.labelRes),
        active = favorite,
        enabled = handler.offers(track, tile.action) && (tile != TrackMenuTile.GO_TO_ALBUM || track.album != null),
    ) { onAction(tile.action) }
}

@Composable
private fun PlayGroup(asRows: Set<TrackMenuTile>, offered: (TrackAction) -> Boolean, onAction: (TrackAction) -> Unit) {
    val play = offered(TrackAction.PlayNow)
    val next = TrackMenuTile.PLAY_NEXT in asRows && offered(TrackAction.PlayNext)
    val queue = TrackMenuTile.ADD_TO_QUEUE in asRows && offered(TrackAction.AddToQueue)
    val playlist = TrackMenuTile.ADD_TO_PLAYLIST in asRows && offered(TrackAction.AddToPlaylist)
    if (listOf(play, next, queue, playlist).none { it }) return
    ActionGroup {
        if (play) {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_play),
                stringResource(R.string.action_play),
                onClick = { onAction(TrackAction.PlayNow) },
            )
        }
        if (next) TileRow(TrackMenuTile.PLAY_NEXT, onAction)
        if (queue) TileRow(TrackMenuTile.ADD_TO_QUEUE, onAction)
        if (playlist) TileRow(TrackMenuTile.ADD_TO_PLAYLIST, onAction)
    }
}

@Composable
private fun GoToGroup(
    track: Track,
    asRows: Set<TrackMenuTile>,
    offered: (TrackAction) -> Boolean,
    onAction: (TrackAction) -> Unit,
) {
    val artist = TrackMenuTile.GO_TO_ARTIST in asRows && offered(TrackAction.GoToArtist)
    val album = TrackMenuTile.GO_TO_ALBUM in asRows && track.album != null && offered(TrackAction.GoToAlbum)
    val genre = !track.genre.isNullOrBlank() && offered(TrackAction.GoToGenre)
    val composers = composersOf(track.extended.composer)
    val composer = composers.isNotEmpty() && offered(TrackAction.GoToComposer)
    val folder = offered(TrackAction.GoToFolder)
    if (listOf(artist, album, genre, composer, folder).none { it }) return
    ActionGroup {
        if (artist) TileRow(TrackMenuTile.GO_TO_ARTIST, onAction)
        if (album) TileRow(TrackMenuTile.GO_TO_ALBUM, onAction)
        if (genre) {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_shapes),
                stringResource(R.string.action_go_to_genre),
                subtitle = track.genre,
                onClick = { onAction(TrackAction.GoToGenre) },
            )
        }
        if (composer) {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_feather),
                stringResource(R.string.action_go_to_composer),
                subtitle = composers.joinToString(COMPOSER_SEPARATOR),
                onClick = { onAction(TrackAction.GoToComposer) },
            )
        }
        if (folder) {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_folder),
                stringResource(R.string.action_go_to_folder),
                onClick = { onAction(TrackAction.GoToFolder) },
            )
        }
    }
}

@Composable
private fun ToolsGroup(
    track: Track,
    asRows: Set<TrackMenuTile>,
    offered: (TrackAction) -> Boolean,
    onAction: (TrackAction) -> Unit,
) {
    // Only a library file can be cut or rung: a stream or an opened document has no row to point at.
    val libraryFile = track.id > 0
    ActionGroup {
        if (TrackMenuTile.FAVORITE in asRows && offered(TrackAction.ToggleFavorite)) {
            ActionRow(
                if (track.isFavorite) {
                    lucideFilled(Lucide.drawable.lucide_ic_heart)
                } else {
                    lucide(Lucide.drawable.lucide_ic_heart)
                },
                stringResource(if (track.isFavorite) R.string.player_remove_favorite else R.string.player_add_favorite),
                onClick = { onAction(TrackAction.ToggleFavorite) },
            )
        }
        if (TrackMenuTile.SHARE in asRows && offered(TrackAction.Share)) TileRow(TrackMenuTile.SHARE, onAction)
        if (TrackMenuTile.EDIT_TAGS in asRows && offered(TrackAction.EditTags)) {
            TileRow(TrackMenuTile.EDIT_TAGS, onAction)
        }
        if (offered(TrackAction.Trim) && libraryFile) {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_scissors),
                stringResource(R.string.action_trim),
                onClick = { onAction(TrackAction.Trim) },
            )
        }
        if (offered(TrackAction.SetAsRingtone) && libraryFile) {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_phone_call),
                stringResource(R.string.action_set_ringtone),
                onClick = { onAction(TrackAction.SetAsRingtone) },
            )
        }
        if (TrackMenuTile.FILE_INFO in asRows && offered(TrackAction.FileInfo)) {
            TileRow(TrackMenuTile.FILE_INFO, onAction)
        }
    }
}

@Composable
private fun TileRow(tile: TrackMenuTile, onAction: (TrackAction) -> Unit) {
    ActionRow(lucide(tile.icon), stringResource(tile.labelRes), onClick = { onAction(tile.action) })
}

@Composable
private fun TrackArtwork(track: Track) {
    val shape = RoundedCornerShape(KitsuRadius.TILE)
    if (track.artworkUri != null) {
        AsyncImage(
            model = track.artworkUri,
            contentDescription = track.album,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp).clip(shape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_music),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val COMPOSER_SEPARATOR = ", "
