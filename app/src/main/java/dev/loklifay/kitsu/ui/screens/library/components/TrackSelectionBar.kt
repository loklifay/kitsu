package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackSelection
import dev.loklifay.kitsu.ui.LocalTrackDeleter
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.ToastCategory
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.delete
import dev.loklifay.kitsu.ui.screens.loudness.LocalLoudnessTagWriting
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistPickerSheet
import dev.loklifay.kitsu.ui.screens.trim.LocalTrackTrimmer
import dev.loklifay.kitsu.ui.viewmodels.CollectionAction
import dev.loklifay.kitsu.ui.viewmodels.PlaylistViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import dev.loklifay.kitsu.ui.viewmodels.rememberCollectionActions
import dev.loklifay.kitsu.ui.viewmodels.rememberNoTracksToast

/**
 * [MultiSelectBar] wired to what library tracks can do with a selection. Every action ends the selection except
 * a delete awaiting confirmation. The selection is ids alone: trimming and deleting read the rows when picked.
 */
@Composable
fun TrackSelectionBar(
    selection: TrackSelection,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    source: PlaybackSource,
    modifier: Modifier = Modifier,
    onEditTags: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    trackActionsViewModel: TrackActionsViewModel = hiltViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
) {
    val collectionActions = rememberCollectionActions()
    val trimmer = LocalTrackTrimmer.current
    val tagWriting = LocalLoudnessTagWriting.current
    val deleter = LocalTrackDeleter.current
    val resources = LocalResources.current
    val noTracks = rememberNoTracksToast()
    val undoLabel = stringResource(R.string.action_undo)
    var pickerIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var confirmDelete by remember { mutableStateOf<List<Track>>(emptyList()) }
    val summary = selection.summary

    fun finish(block: (List<Long>) -> Unit): () -> Unit = {
        val ids = selection.ids
        onClear()
        if (ids.isNotEmpty()) block(ids)
    }

    fun perform(action: CollectionAction): () -> Unit = finish { ids ->
        collectionActions.performOnIds(action, source) { ids.toLongArray() }
    }

    val setFavorite: (Boolean) -> () -> Unit = { favorite ->
        finish { ids ->
            // Only what this tap changed is put back, not the tracks that were favourites already.
            trackActionsViewModel.setFavorites(ids, favorite) { changed ->
                val plural = if (favorite) R.plurals.tracks_favorited else R.plurals.tracks_unfavorited
                ToastManager.undoable(resources.getQuantityString(plural, changed.size, changed.size), undoLabel) {
                    trackActionsViewModel.setFavorites(changed, !favorite)
                }
            }
        }
    }

    MultiSelectBar(
        selectedCount = selection.ids.size,
        isVisible = selection.ids.isNotEmpty(),
        onClose = onClear,
        onSelectAll = onSelectAll,
        allSelected = allSelected,
        onAddToQueue = perform(CollectionAction.ADD_TO_QUEUE),
        onAddToPlaylist = { pickerIds = selection.ids },
        onFavorite = setFavorite(true),
        allFavorite = summary.allFavorite,
        onUnfavorite = setFavorite(false),
        onPlay = perform(CollectionAction.PLAY),
        onPlayNext = perform(CollectionAction.PLAY_NEXT),
        onEditTags = onEditTags,
        onTrim = trimmer?.takeIf { summary.filesOnly }?.let {
            finish { ids -> trackActionsViewModel.withTracks(ids, noTracks, it::trimMany) }
        },
        onWriteLoudness = tagWriting?.let { writing -> finish(writing::write) },
        onRemoveFromPlaylist = onRemoveFromPlaylist?.let { remove ->
            {
                remove()
                onClear()
            }
        },
        onHide = finish { ids ->
            trackActionsViewModel.setHidden(ids, hidden = true)
            ToastManager.undoable(resources.getQuantityString(R.plurals.tracks_hidden, ids.size, ids.size), undoLabel) {
                trackActionsViewModel.setHidden(ids, hidden = false)
            }
        }.takeIf { onRemoveFromPlaylist == null },
        onDelete = {
            val ids = selection.ids
            if (deleter.confirmsInApp) {
                trackActionsViewModel.withTracks(ids, noTracks) { confirmDelete = it }
            } else {
                onClear()
                trackActionsViewModel.withTracks(ids, noTracks, deleter::delete)
            }
        }.takeIf { summary.filesOnly && onRemoveFromPlaylist == null },
        modifier = modifier,
    )

    if (pickerIds.isNotEmpty()) {
        val picked = pickerIds
        val playlists by playlistViewModel.userPlaylists.collectAsStateWithLifecycle()
        val added = stringResource(R.string.added_to_playlist)
        val done: () -> Unit = {
            pickerIds = emptyList()
            onClear()
            ToastManager.show(added, ToastType.SUCCESS, category = ToastCategory.CONFIRMATION)
        }
        PlaylistPickerSheet(
            playlists = playlists,
            trackCount = picked.size,
            trackIds = picked,
            onDismiss = { pickerIds = emptyList() },
            onPlaylistSelect = { playlistId ->
                playlistViewModel.addTracksToPlaylist(playlistId, picked)
                done()
            },
            onCreateNew = { name ->
                playlistViewModel.createPlaylistWithTracks(name, picked)
                done()
            },
        )
    }

    if (confirmDelete.isNotEmpty()) {
        val doomed = confirmDelete
        KitsuDialog(
            onDismiss = { confirmDelete = emptyList() },
            title = pluralStringResource(R.plurals.delete_tracks_title, doomed.size, doomed.size),
            confirm = DialogAction(
                stringResource(R.string.action_delete),
                destructive = true,
                icon = Lucide.drawable.lucide_ic_trash_2,
            ) {
                confirmDelete = emptyList()
                onClear()
                deleter.delete(doomed)
            },
            icon = lucide(Lucide.drawable.lucide_ic_trash_2),
        ) {
            DialogMessage(stringResource(R.string.delete_tracks_message))
        }
    }
}
