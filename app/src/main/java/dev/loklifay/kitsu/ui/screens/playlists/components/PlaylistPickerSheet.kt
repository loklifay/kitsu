package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.clearTextTrailing
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.viewmodels.PlaylistPickerViewModel
import dev.loklifay.kitsu.ui.viewmodels.matchesFilter
import dev.loklifay.kitsu.ui.viewmodels.narrowedBy

/** "Add to playlist" picker; a playlist already holding all [trackIds] is ticked but may still repeat a track. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPickerSheet(
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onPlaylistSelect: (Long) -> Unit,
    onCreateNew: (String) -> Unit,
    trackCount: Int = 1,
    trackIds: List<Long> = emptyList(),
    pickerViewModel: PlaylistPickerViewModel = hiltViewModel(),
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val holding by remember(trackIds) { pickerViewModel.playlistsHolding(trackIds) }
        .collectAsStateWithLifecycle(emptySet())
    val shown = remember(playlists, query) { playlists.narrowedBy(query, Playlist::matchesFilter) }

    if (showCreateDialog) {
        NamePromptDialog(
            title = stringResource(R.string.playlist_new),
            confirmText = stringResource(R.string.action_create),
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                showCreateDialog = false
                onCreateNew(name)
            },
        )
    }

    KitsuBottomSheet(onDismiss = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                SheetTitle(stringResource(R.string.action_add_to_playlist))
                if (trackCount > 1) {
                    Text(
                        text = pluralStringResource(R.plurals.tracks_count, trackCount, trackCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            ActionGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_plus),
                    label = stringResource(R.string.playlist_create),
                    onClick = { showCreateDialog = true },
                )
            }

            if (playlists.size > SEARCH_THRESHOLD) {
                KitsuTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.playlist_search_hint),
                    leadingIcon = lucide(Lucide.drawable.lucide_ic_search),
                    trailingIcon = clearTextTrailing(query) { query = "" },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 12.dp),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (shown.isEmpty() && query.isNotBlank()) {
                NoResultsState(query = query)
            }

            LazyColumn {
                items(shown, key = { it.id }) { playlist ->
                    PickerRow(
                        playlist = playlist,
                        holds = playlist.id in holding,
                        onClick = { onPlaylistSelect(playlist.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerRow(playlist: Playlist, holds: Boolean, onClick: () -> Unit) {
    val alreadyThere = stringResource(R.string.playlist_already_added)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics { if (holds) stateDescription = alreadyThere }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistCoverArt(playlist = playlist, size = 48.dp, cornerRadius = 12.dp)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (holds) alreadyThere else playlistSubtitle(playlist),
                style = MaterialTheme.typography.bodySmall,
                color = if (holds) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (holds) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_circle_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** Below this many playlists the whole list fits without a filter field. */
private const val SEARCH_THRESHOLD = 6
