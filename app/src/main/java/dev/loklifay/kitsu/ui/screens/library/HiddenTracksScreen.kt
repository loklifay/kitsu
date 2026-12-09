package dev.loklifay.kitsu.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.FloatingSearchField
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.segmentShape
import dev.loklifay.kitsu.ui.screens.library.components.SelectionCheck
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.HiddenKind
import dev.loklifay.kitsu.ui.viewmodels.HiddenRow
import dev.loklifay.kitsu.ui.viewmodels.HiddenTracksViewModel

/**
 * Tracks hidden everywhere, tracks hidden from the all-tracks list, and hidden folders; anything returned can be
 * taken back from the toast.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod")
fun HiddenTracksScreen(onNavigateBack: () -> Unit = {}, viewModel: HiddenTracksViewModel = hiltViewModel()) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val kind by viewModel.kind.collectAsStateWithLifecycle()
    val kinds = HiddenKind.entries
    val resources = LocalResources.current
    val undoLabel = stringResource(R.string.action_undo)
    var query by remember { mutableStateOf("") }
    BackHandler(enabled = selectedIds.isNotEmpty(), onBack = viewModel::clearSelection)

    /** Returns [ids] to view with one toast that can put them away again. */
    val restore: (Collection<Long>) -> Unit = { ids ->
        if (ids.isNotEmpty()) {
            val restoredKind = kind
            val set = ids.toSet()
            if (restoredKind == HiddenKind.FOLDERS) {
                viewModel.setFoldersHidden(set, hidden = false)
            } else {
                viewModel.setTracksHidden(set, hidden = false, kind = restoredKind)
            }
            ToastManager.undoable(
                resources.getQuantityString(R.plurals.hidden_restored, set.size, set.size),
                undoLabel,
            ) {
                if (restoredKind == HiddenKind.FOLDERS) {
                    viewModel.setFoldersHidden(set, hidden = true)
                } else {
                    viewModel.setTracksHidden(set, hidden = true, kind = restoredKind)
                }
            }
            viewModel.clearSelection()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (selectedIds.isNotEmpty()) {
                        Text(stringResource(R.string.selection_selected, selectedIds.size))
                    } else {
                        Column {
                            Text(stringResource(R.string.hidden_tracks_title))
                            if (rows.isNotEmpty()) {
                                Text(
                                    text = if (kind == HiddenKind.FOLDERS) {
                                        pluralStringResource(R.plurals.folders_count, rows.size, rows.size)
                                    } else {
                                        pluralStringResource(R.plurals.tracks_count, rows.size, rows.size)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    if (selectedIds.isNotEmpty()) {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(
                                lucide(Lucide.drawable.lucide_ic_x),
                                contentDescription = stringResource(R.string.action_cancel),
                            )
                        }
                    } else {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                lucide(Lucide.drawable.lucide_ic_arrow_left),
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    }
                },
                actions = {
                    if (rows.isNotEmpty()) {
                        val selecting = selectedIds.isNotEmpty()
                        FilledTonalButton(
                            onClick = { restore(if (selecting) selectedIds else rows.map { it.id }) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            Icon(
                                lucide(Lucide.drawable.lucide_ic_eye),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (selecting) R.string.hidden_tracks_unhide else R.string.hidden_tracks_unhide_all,
                                ),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            SlidingSegmentedControl(
                options = kinds.map { stringResource(it.labelRes) },
                icons = kinds.map { lucide(it.iconRes) },
                selectedIndex = kinds.indexOf(kind),
                onSelect = { viewModel.show(kinds[it]) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            FloatingSearchField(
                query = query,
                onQueryChange = {
                    query = it
                    viewModel.setQuery(it)
                },
                placeholder = stringResource(R.string.library_search_placeholder),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            HiddenList(
                rows = rows,
                isFolder = kind == HiddenKind.FOLDERS,
                emptyIcon = kind.iconRes,
                emptyMessage = stringResource(kind.emptyRes),
                searching = query.isNotBlank(),
                selectedIds = selectedIds,
                onToggle = viewModel::toggleSelected,
                onRestore = { id -> restore(listOf(id)) },
            )
        }
    }
}

@Composable
private fun HiddenList(
    rows: List<HiddenRow>,
    isFolder: Boolean,
    @DrawableRes emptyIcon: Int,
    emptyMessage: String,
    searching: Boolean,
    selectedIds: Set<Long>,
    onToggle: (Long) -> Unit,
    onRestore: (Long) -> Unit,
) {
    when {
        rows.isEmpty() && searching -> NoResultsState()

        rows.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(icon = lucide(emptyIcon), message = emptyMessage)
        }

        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = LocalBottomOverlayPadding.current,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                HiddenItem(
                    row = row,
                    isFolder = isFolder,
                    index = index,
                    count = rows.size,
                    selected = row.id in selectedIds,
                    selecting = selectedIds.isNotEmpty(),
                    onToggle = { onToggle(row.id) },
                    onRestore = { onRestore(row.id) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

private val HiddenKind.labelRes: Int
    get() = when (this) {
        HiddenKind.EVERYWHERE -> R.string.hidden_kind_everywhere
        HiddenKind.LIBRARY -> R.string.hidden_kind_library
        HiddenKind.FOLDERS -> R.string.hidden_kind_folders
    }

private val HiddenKind.iconRes: Int
    get() = when (this) {
        HiddenKind.EVERYWHERE -> Lucide.drawable.lucide_ic_eye_off
        HiddenKind.LIBRARY -> Lucide.drawable.lucide_ic_library_big
        HiddenKind.FOLDERS -> Lucide.drawable.lucide_ic_folder_x
    }

private val HiddenKind.emptyRes: Int
    get() = when (this) {
        HiddenKind.EVERYWHERE -> R.string.hidden_tracks_empty
        HiddenKind.LIBRARY -> R.string.hidden_from_library_empty
        HiddenKind.FOLDERS -> R.string.hidden_folders_empty
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
@Suppress("LongParameterList")
private fun HiddenItem(
    row: HiddenRow,
    isFolder: Boolean,
    index: Int,
    count: Int,
    selected: Boolean,
    selecting: Boolean,
    onToggle: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(segmentShape(index, count))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
            )
            .combinedClickable(
                onClickLabel = if (selecting) stringResource(R.string.action_select) else null,
                onLongClickLabel = stringResource(R.string.action_select),
                onClick = { if (selecting) onToggle() },
                onLongClick = onToggle,
            )
            .semantics { this.selected = selected }
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(KitsuRadius.M))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (row.artworkUri != null) {
                AsyncImage(
                    model = row.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = lucide(
                        if (isFolder) Lucide.drawable.lucide_ic_folder else Lucide.drawable.lucide_ic_music,
                    ),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            SelectionCheck(selected = selected, checkSize = 22.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (isFolder) row.subtitle else artistLabel(row.subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        IconButton(onClick = onRestore) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_eye),
                contentDescription = stringResource(R.string.hidden_tracks_unhide),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
