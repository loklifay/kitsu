package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.ui.LocalTrackDeleter
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberHideWithUndo
import dev.loklifay.kitsu.ui.deleteNeedsInAppConfirm
import dev.loklifay.kitsu.ui.invoke
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistPickerSheet
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlaylistViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel

/**
 * The four dialogs every track list opens (context menu, file info, playlist picker, delete
 * confirmation) and the [TrackActionHandler] that fills them.
 */
@Stable
class TrackScreenActions internal constructor(
    val handler: TrackActionHandler,
    internal val removesFromPlaylist: Boolean,
    internal val contextMenuTrack: MutableState<Track?>,
    internal val dialogs: TrackDialogState,
) {
    /** What the long press and the "⋮" of every row do. */
    fun openMenu(track: Track) {
        contextMenuTrack.value = track
    }
}

/**
 * [onPlayNow] stays a callback because it plays in the screen's own list order. Given
 * [onRemoveFromPlaylist], removing drops the entry instead of deleting the file; [canRemove] is false for
 * lists that do not own their files.
 */
@Composable
@Suppress("LongParameterList")
fun rememberTrackScreenActions(
    onPlayNow: (Track) -> Unit,
    navigation: TrackNavigation,
    onRemoveFromPlaylist: ((Track) -> Unit)? = null,
    canAddToPlaylist: Boolean = true,
    canRemove: Boolean = true,
    canHide: Boolean = true,
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
    trackActionsViewModel: TrackActionsViewModel = hiltViewModel(),
): TrackScreenActions {
    val contextMenuTrack = remember { mutableStateOf<Track?>(null) }
    val dialogs = remember { TrackDialogState() }

    val trackDeleter = LocalTrackDeleter.current
    val hideWithUndo = rememberHideWithUndo(trackActionsViewModel::hideTrack, trackActionsViewModel::unhideTrack)

    val handler = rememberTrackActionHandler(
        onPlayNow = onPlayNow,
        onToggleFavorite = trackActionsViewModel::toggleFavorite,
        onShowFileInfo = { track -> dialogs.fileInfo = track },
        onAddToPlaylist = if (canAddToPlaylist) {
            { track -> dialogs.playlistPicker = track }
        } else {
            null
        },
        onRemove = when {
            onRemoveFromPlaylist != null -> onRemoveFromPlaylist
            canRemove -> { track: Track ->
                if (deleteNeedsInAppConfirm) dialogs.deleteConfirm = track else trackDeleter(track)
            }
            else -> null
        },
        onHide = if (canHide) {
            { track -> hideWithUndo(track.id) }
        } else {
            null
        },
        navigation = navigation,
        playerViewModel = playerViewModel,
        trackActionsViewModel = trackActionsViewModel,
    )

    return remember(handler) {
        TrackScreenActions(
            handler,
            removesFromPlaylist = onRemoveFromPlaylist != null,
            contextMenuTrack,
            dialogs,
        )
    }
}

/**
 * Draws whichever of the four dialogs is open. [TrackDetailScaffold] calls this itself; a screen
 * that builds its own list calls it directly.
 */
@Composable
fun TrackScreenDialogs(actions: TrackScreenActions) {
    actions.contextMenuTrack.value?.let { track ->
        TrackContextMenu(
            track = track,
            handler = actions.handler,
            removeFromPlaylist = actions.removesFromPlaylist,
            onDismiss = { actions.contextMenuTrack.value = null },
        )
    }

    TrackDialogs(handler = actions.handler, state = actions.dialogs)
}

/** Which of [TrackDialogs] is open, for the track it was opened on; none at all while every field is null. */
@Stable
class TrackDialogState {
    var fileInfo by mutableStateOf<Track?>(null)
    var playlistPicker by mutableStateOf<Track?>(null)
    var deleteConfirm by mutableStateOf<Track?>(null)

    val isOpen: Boolean get() = fileInfo != null || playlistPicker != null || deleteConfirm != null
}

/**
 * The dialogs a track action opens (file info, the playlist picker, the delete confirmation), the same
 * from a list and from the player; each shows while its state holds a track and clears it on closing.
 */
@Composable
fun TrackDialogs(
    handler: TrackActionHandler,
    state: TrackDialogState,
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
) {
    val resources = LocalResources.current
    val trackDeleter = LocalTrackDeleter.current

    state.fileInfo?.let { track ->
        FileInfoSheet(track = track, handler = handler, onDismiss = { state.fileInfo = null })
    }

    state.playlistPicker?.let { track ->
        val userPlaylists by playlistViewModel.userPlaylists.collectAsStateWithLifecycle()
        PlaylistPickerSheet(
            playlists = userPlaylists,
            trackIds = listOf(track.id),
            onDismiss = { state.playlistPicker = null },
            onPlaylistSelect = { playlistId ->
                playlistViewModel.addTrackToPlaylist(playlistId, track.id)
                state.playlistPicker = null
                ToastManager.show(resources.getString(R.string.added_to_playlist), ToastType.SUCCESS)
            },
            onCreateNew = { name ->
                playlistViewModel.createPlaylistWithTrack(name, track.id)
                state.playlistPicker = null
                ToastManager.show(resources.getString(R.string.added_to_playlist), ToastType.SUCCESS)
            },
        )
    }

    state.deleteConfirm?.let { track ->
        KitsuDialog(
            onDismiss = { state.deleteConfirm = null },
            title = stringResource(R.string.delete_track_title),
            confirm = DialogAction(
                label = stringResource(R.string.action_delete),
                destructive = true,
                icon = Lucide.drawable.lucide_ic_trash_2,
                onClick = {
                    // The deleter drops the track from the queue itself, so a playing one moves on.
                    trackDeleter(track)
                    state.deleteConfirm = null
                },
            ),
            icon = lucide(Lucide.drawable.lucide_ic_trash_2),
        ) {
            DialogMessage(stringResource(R.string.delete_track_message, track.title))
        }
    }
}
