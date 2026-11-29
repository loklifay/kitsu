package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.service.PlaylistFormat
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.QuickAction
import dev.loklifay.kitsu.ui.components.common.SingleChoiceSheet
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.util.formatDuration

/** The one playlist menu for the list and both playlist screens; [canGoToPlaying] holds only on a playlist's screen. */
@Composable
fun PlaylistContextMenu(
    playlist: Playlist,
    onAction: (PlaylistAction) -> Unit,
    onDismiss: () -> Unit,
    canGoToPlaying: Boolean = false,
) {
    val act: (PlaylistAction) -> () -> Unit = { action ->
        {
            onDismiss()
            onAction(action)
        }
    }
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(title = playlist.name, subtitle = playlistSubtitle(playlist)) {
                PlaylistCoverArt(playlist = playlist, size = 56.dp, cornerRadius = KitsuRadius.TILE)
            }
        },
        quickActions = listOf(
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_play),
                stringResource(R.string.action_play),
                onClick = act(PlaylistAction.Play),
            ),
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_shuffle),
                stringResource(R.string.action_shuffle),
                onClick = act(PlaylistAction.Shuffle),
            ),
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_skip_forward),
                stringResource(R.string.action_play_next),
                onClick = act(PlaylistAction.PlayNext),
            ),
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_list_music),
                stringResource(R.string.action_add_to_queue),
                onClick = act(PlaylistAction.AddToQueue),
            ),
        ),
    ) {
        if (canGoToPlaying) {
            ActionGroup {
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_locate_fixed),
                    stringResource(R.string.playlist_go_to_playing),
                    onClick = act(PlaylistAction.GoToPlaying),
                )
            }
        }
        ActionGroup {
            if (playlist.isSmart) {
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_sliders_horizontal),
                    stringResource(R.string.smart_edit_rules),
                    onClick = act(PlaylistAction.EditRules),
                )
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_refresh_cw),
                    stringResource(R.string.smart_refresh),
                    onClick = act(PlaylistAction.Refresh),
                )
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_list_checks),
                    stringResource(R.string.smart_convert),
                    onClick = act(PlaylistAction.Convert),
                )
            } else {
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_list_plus),
                    stringResource(R.string.playlist_add_tracks),
                    onClick = act(PlaylistAction.AddTracks),
                )
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_pencil),
                    stringResource(R.string.playlist_edit),
                    onClick = act(PlaylistAction.EditInfo),
                )
            }
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_image),
                stringResource(R.string.cover_picker_title),
                onClick = act(PlaylistAction.ChangeCover),
            )
        }
        ActionGroup {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_pin),
                stringResource(if (playlist.isPinned) R.string.playlist_unpin else R.string.playlist_pin),
                onClick = act(PlaylistAction.TogglePin),
            )
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_smartphone),
                stringResource(R.string.playlist_add_shortcut),
                onClick = act(PlaylistAction.AddShortcut),
            )
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_copy),
                stringResource(R.string.playlist_duplicate),
                onClick = act(PlaylistAction.Duplicate),
            )
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_file_down),
                stringResource(R.string.playlist_export),
                onClick = act(PlaylistAction.Export),
            )
        }
        ActionGroup {
            if (!playlist.isSmart && playlist.trackCount > 0) {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_list_x),
                    label = stringResource(R.string.playlist_clear),
                    destructive = true,
                    onClick = act(PlaylistAction.Clear),
                )
            }
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_trash_2),
                label = stringResource(R.string.action_delete),
                destructive = true,
                onClick = act(PlaylistAction.Delete),
            )
        }
    }
}

/** Which file an export writes, with what each one is for; picking one opens the system's save dialog. */
@Composable
fun PlaylistExportFormatSheet(onSelect: (PlaylistFormat) -> Unit, onDismiss: () -> Unit) {
    SingleChoiceSheet(
        title = stringResource(R.string.playlist_export),
        subtitle = stringResource(R.string.playlist_export_hint),
        options = PlaylistFormat.entries.map { format ->
            format to stringResource(
                when (format) {
                    PlaylistFormat.M3U -> R.string.playlist_format_m3u
                    PlaylistFormat.M3U8 -> R.string.playlist_format_m3u8
                    PlaylistFormat.PLS -> R.string.playlist_format_pls
                },
            )
        },
        // No format is "current": every pick is a new file, so none starts ticked.
        selectedKey = null,
        onSelect = { format -> format?.let(onSelect) },
        onDismiss = onDismiss,
        optionIcon = { format ->
            Icon(
                imageVector = lucide(
                    if (format == PlaylistFormat.PLS) {
                        Lucide.drawable.lucide_ic_file_text
                    } else {
                        Lucide.drawable.lucide_ic_file_music
                    },
                ),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
        },
    )
}

@Composable
fun playlistSubtitle(playlist: Playlist): String {
    val count = pluralStringResource(R.plurals.tracks_count, playlist.trackCount, playlist.trackCount)
    return if (playlist.totalDuration > 0) "$count • ${playlist.totalDuration.formatDuration()}" else count
}
