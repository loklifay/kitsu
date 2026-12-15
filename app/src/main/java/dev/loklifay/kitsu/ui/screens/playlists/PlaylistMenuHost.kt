package dev.loklifay.kitsu.ui.screens.playlists

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.playbackSource
import dev.loklifay.kitsu.domain.service.PlaylistFormat
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.playlist.CoverPickerSheet
import dev.loklifay.kitsu.ui.screens.playlists.components.NamePromptDialog
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistAction
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistContextMenu
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistDraft
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistEditorSheet
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistExportFormatSheet
import dev.loklifay.kitsu.ui.viewmodels.CollectionAction
import dev.loklifay.kitsu.ui.viewmodels.PlaylistViewModel
import dev.loklifay.kitsu.ui.viewmodels.rememberCollectionActions

/**
 * The playlist menu and everything it opens, shared by the list and both playlist screens. Delete and clear
 * act at once with an undo toast. [viewModel] is the screen's own: Hilt hands one instance to a destination.
 */
@Composable
fun PlaylistMenuHost(
    menuFor: Playlist?,
    onDismissMenu: () -> Unit,
    onAddTracks: (Long) -> Unit,
    onEditRules: (Long) -> Unit,
    onDelete: () -> Unit = {},
    onGoToPlaying: (() -> Unit)? = null,
    /** The list on screen, in its order; an open playlist plays, exports and copies it. */
    shownIds: LongArray? = null,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val resources = LocalResources.current
    val collectionActions = rememberCollectionActions()
    var editing by remember { mutableStateOf<PlaylistEdit?>(null) }
    var cover by remember { mutableStateOf<Playlist?>(null) }
    var duplicating by remember { mutableStateOf<Playlist?>(null) }
    var converting by remember { mutableStateOf<Playlist?>(null) }
    var exportChoice by remember { mutableStateOf<Playlist?>(null) }
    // Saved: the process may die while the system file picker is in front. The launcher names the format.
    var exportingId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Not saved: a long list exceeds the Bundle limit.
    var exportingIds by remember { mutableStateOf<LongArray?>(null) }

    val exportLaunchers = PlaylistFormat.entries.associateWith { format ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mimeType)) { uri: Uri? ->
            val playlistId = exportingId
            exportingId = null
            if (uri != null &&
                playlistId != null
            ) {
                viewModel.exportById(playlistId, uri, format, exportingIds ?: shownIds)
            }
        }
    }

    val undoLabel = stringResource(R.string.action_undo)
    val perform: (Playlist, PlaylistAction) -> Unit = { playlist, action ->
        val play: (CollectionAction) -> Unit = { collectionAction ->
            collectionActions.performOnIds(
                action = collectionAction,
                source = playlist.playbackSource(),
                loadIds = { shownIds ?: viewModel.idsOf(playlist) },
            )
        }
        when (action) {
            PlaylistAction.Play -> play(CollectionAction.PLAY)

            PlaylistAction.Shuffle -> play(CollectionAction.SHUFFLE)

            PlaylistAction.PlayNext -> play(CollectionAction.PLAY_NEXT)

            PlaylistAction.AddToQueue -> play(CollectionAction.ADD_TO_QUEUE)

            PlaylistAction.GoToPlaying -> onGoToPlaying?.invoke()

            PlaylistAction.AddTracks -> onAddTracks(playlist.id)

            PlaylistAction.EditInfo -> editing = PlaylistEdit(playlist, PlaylistDraft.of(playlist))

            PlaylistAction.EditRules -> onEditRules(playlist.id)

            PlaylistAction.Refresh -> viewModel.refreshSmartPlaylist(playlist.id)

            PlaylistAction.Convert -> converting = playlist

            PlaylistAction.ChangeCover -> cover = playlist

            PlaylistAction.TogglePin -> viewModel.setPinned(playlist.id, !playlist.isPinned)

            PlaylistAction.AddShortcut -> viewModel.addHomeScreenShortcut(playlist.id)

            PlaylistAction.Duplicate -> duplicating = playlist

            PlaylistAction.Export -> exportChoice = playlist

            PlaylistAction.Clear -> viewModel.clearPlaylist(playlist.id) { restore ->
                ToastManager.undoable(resources.getString(R.string.playlist_cleared, playlist.name), undoLabel) {
                    restore()
                }
            }

            PlaylistAction.Delete -> viewModel.deletePlaylist(playlist.id) { pending ->
                ToastManager.undoable(
                    message = resources.getString(R.string.playlist_deleted_named, pending.label),
                    undoDescription = undoLabel,
                    onExpired = { pending.commit() },
                ) { pending.undo() }
                onDelete()
            }
        }
    }

    menuFor?.let { playlist ->
        PlaylistContextMenu(
            playlist = playlist,
            onAction = { perform(playlist, it) },
            onDismiss = onDismissMenu,
            canGoToPlaying = onGoToPlaying != null,
        )
    }

    editing?.let { edit ->
        // Live, so the cover just picked shows when the editor comes back; gone means deleted meanwhile.
        val live by remember(edit.opened.id) { viewModel.playlist(edit.opened.id) }
            .collectAsStateWithLifecycle(edit.opened)
        val playlist = live
        if (playlist == null) {
            LaunchedEffect(Unit) { editing = null }
        } else if (cover == null) {
            // Only covered while the picker is up: the same draft comes back with the editor.
            PlaylistEditorSheet(
                title = stringResource(R.string.playlist_edit),
                confirmText = stringResource(R.string.action_save),
                existing = playlist,
                draft = edit.draft,
                onOpenCoverPicker = { cover = playlist },
                onDismiss = { editing = null },
                onConfirm = { name, description, _, icon ->
                    editing = null
                    viewModel.updatePlaylistInfo(playlist.id, name, description, icon)
                },
            )
        }
    }

    cover?.let { playlist ->
        PlaylistCoverSheet(
            playlist = playlist,
            onLoadArtwork = viewModel::coverChoices,
            onPickFromTrack = { uri -> viewModel.setCoverFromTrackArt(playlist.id, uri) },
            onPickFromGallery = { uri -> viewModel.setCoverFromGallery(playlist.id, uri) },
            onGenerateMosaic = { viewModel.generateMosaicCover(playlist.id) },
            onReset = { viewModel.resetCover(playlist.id) },
            onDismiss = { cover = null },
        )
    }

    duplicating?.let { playlist ->
        NamePromptDialog(
            title = stringResource(R.string.playlist_duplicate),
            confirmText = stringResource(R.string.playlist_duplicate),
            initialValue = stringResource(R.string.playlist_copy_suffix, playlist.name),
            icon = Lucide.drawable.lucide_ic_copy,
            onDismiss = { duplicating = null },
            onConfirm = { name ->
                duplicating = null
                viewModel.duplicatePlaylist(playlist.id, name)
            },
        )
    }

    converting?.let { playlist ->
        NamePromptDialog(
            title = stringResource(R.string.smart_convert),
            confirmText = stringResource(R.string.action_create),
            initialValue = playlist.name,
            icon = Lucide.drawable.lucide_ic_list_checks,
            onDismiss = { converting = null },
            onConfirm = { name ->
                converting = null
                viewModel.convertSmartToRegular(playlist.id, name, shownIds)
            },
        )
    }

    exportChoice?.let { playlist ->
        PlaylistExportFormatSheet(
            onSelect = { format ->
                exportingId = playlist.id
                exportingIds = shownIds
                exportLaunchers.getValue(format).launch("${playlist.name}.${format.extension}")
            },
            onDismiss = { exportChoice = null },
        )
    }
}

private class PlaylistEdit(val opened: Playlist, val draft: PlaylistDraft)

/** Shared cover picker wiring; takes callbacks, so the sheet stays a plain component. */
@Composable
fun PlaylistCoverSheet(
    playlist: Playlist,
    onLoadArtwork: suspend (playlistId: Long) -> List<String>,
    onPickFromTrack: (String) -> Unit,
    onPickFromGallery: (Uri) -> Unit,
    onGenerateMosaic: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var artworks by remember(playlist.id) { mutableStateOf(emptyList<String>()) }
    val loadArtwork by rememberUpdatedState(onLoadArtwork)
    LaunchedEffect(playlist.id) { artworks = loadArtwork(playlist.id) }
    CoverPickerSheet(
        trackArtworkUris = artworks,
        currentCoverUri = playlist.coverUri,
        onSelectFromTrackArt = onPickFromTrack,
        onSelectFromGallery = onPickFromGallery,
        onGenerateMosaic = onGenerateMosaic,
        onReset = onReset,
        onDismiss = onDismiss,
    )
}
