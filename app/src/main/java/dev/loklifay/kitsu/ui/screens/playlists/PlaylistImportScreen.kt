package dev.loklifay.kitsu.ui.screens.playlists

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.ui.components.common.AppBarTitle
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuCheckbox
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.SectionLabel
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.navigation.decodeRouteArg
import dev.loklifay.kitsu.ui.screens.library.components.TrackListItem
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistPickerSheet
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.ImportEvent
import dev.loklifay.kitsu.ui.viewmodels.ImportRow
import dev.loklifay.kitsu.ui.viewmodels.ImportState
import dev.loklifay.kitsu.ui.viewmodels.PlaylistImportViewModel

/** Review screen for an imported playlist; nothing is written until the bottom button is pressed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistImportScreen(
    sourceUri: String,
    onNavigateBack: () -> Unit = {},
    onOpenPlaylist: (Long) -> Unit = {},
    viewModel: PlaylistImportViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val defaultPlaylistName = stringResource(R.string.playlist_default_name)
    val sourceLabel by viewModel.sourceLabel.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val pickingFor by viewModel.pickingFor.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val submitting by viewModel.submitting.collectAsStateWithLifecycle()
    // The suggested name arrives with the parsed file; after that the field owns its text.
    var name by rememberSaveable(state is ImportState.Ready) { mutableStateOf(viewModel.name.value) }

    var showPlaylistPicker by remember { mutableStateOf(false) }
    val openPlaylist by rememberUpdatedState(onOpenPlaylist)

    LaunchedEffect(sourceUri) { viewModel.load(Uri.parse(decodeRouteArg(sourceUri))) }

    val saveUnmatchedLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri: Uri? -> uri?.let { viewModel.exportUnmatched(it) } }

    LaunchedEffect(event) {
        when (val current = event) {
            is ImportEvent.Created -> {
                openPlaylist(current.playlistId)
                viewModel.consumeEvent()
            }

            is ImportEvent.AddedToExisting -> {
                ToastManager.show(
                    resources.getString(R.string.import_added_to_existing, current.count),
                    ToastType.SUCCESS,
                )
                openPlaylist(current.playlistId)
                viewModel.consumeEvent()
            }

            is ImportEvent.UnmatchedExported -> {
                context.showToast(R.string.import_unmatched_saved, ToastType.SUCCESS)
                viewModel.consumeEvent()
            }

            ImportEvent.Error -> {
                context.showToast(R.string.import_failed, ToastType.ERROR)
                viewModel.consumeEvent()
            }

            null -> Unit
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    AppBarTitle(title = stringResource(R.string.import_title), subtitle = sourceLabel)
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            when (val current = state) {
                is ImportState.Loading -> CenteredMessage(stringResource(R.string.import_reading), busy = true)

                ImportState.Failed -> CenteredMessage(stringResource(R.string.import_failed))

                is ImportState.Ready -> if (current.rows.isEmpty()) {
                    CenteredMessage(stringResource(R.string.import_nothing_parsed))
                } else {
                    ImportContent(
                        rows = current.rows,
                        name = name,
                        submitting = submitting,
                        onNameChange = {
                            name = it
                            viewModel.setName(it)
                        },
                        onToggleRow = viewModel::toggleRow,
                        onSelectAll = viewModel::setAllIncluded,
                        onFindManually = viewModel::openPicker,
                        onSaveMissing = { saveUnmatchedLauncher.launch("$name-unmatched.txt") },
                        onCreate = { viewModel.createPlaylist(defaultPlaylistName) },
                        onAddToExisting = { showPlaylistPicker = true },
                    )
                }
            }
        }
    }

    if (showPlaylistPicker) {
        PlaylistPickerSheet(
            playlists = playlists,
            trackIds = (state as? ImportState.Ready)?.rows.orEmpty().filter { it.included }.mapNotNull { it.track?.id },
            onDismiss = { showPlaylistPicker = false },
            onPlaylistSelect = { playlistId ->
                showPlaylistPicker = false
                viewModel.addToExisting(playlistId)
            },
            onCreateNew = { newName ->
                showPlaylistPicker = false
                viewModel.setName(newName)
                viewModel.createPlaylist(defaultPlaylistName)
            },
        )
    }

    if (pickingFor != null) {
        // Typed text stays local: a round trip through the ViewModel's flow drops fast keystrokes.
        var query by rememberSaveable(pickingFor) { mutableStateOf(viewModel.pickerQuery.value) }
        val results by viewModel.pickerResults.collectAsStateWithLifecycle()
        ManualMatchSheet(
            query = query,
            results = results,
            onQueryChange = {
                query = it
                viewModel.setPickerQuery(it)
            },
            onPick = { track -> pickingFor?.let { viewModel.assign(it, track) } },
            onDismiss = viewModel::closePicker,
        )
    }
}

@Composable
private fun ImportContent(
    rows: List<ImportRow>,
    name: String,
    submitting: Boolean,
    onNameChange: (String) -> Unit,
    onToggleRow: (Int) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onFindManually: (Int) -> Unit,
    onSaveMissing: () -> Unit,
    onCreate: () -> Unit,
    onAddToExisting: () -> Unit,
) {
    val matched = rows.filter { it.isMatched }
    val unmatched = rows.filterNot { it.isMatched }
    val selectedCount = rows.count { it.included }
    val uncertainCount = matched.count { it.isUncertain }
    val allSelected = matched.isNotEmpty() && matched.all { it.included }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            item {
                ImportSummary(
                    matchedCount = matched.size,
                    totalCount = rows.size,
                    uncertainCount = uncertainCount,
                )
            }

            if (matched.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = stringResource(R.string.import_section_matched, matched.size),
                        actionLabel = stringResource(
                            if (allSelected) R.string.import_select_none else R.string.import_select_all,
                        ),
                        onAction = { onSelectAll(!allSelected) },
                    )
                }
                items(matched, key = { it.id }) { row ->
                    MatchedRow(row = row, onToggle = { onToggleRow(row.id) }, onReplace = { onFindManually(row.id) })
                }
            }

            if (unmatched.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = stringResource(R.string.import_section_unmatched, unmatched.size),
                        actionLabel = stringResource(R.string.import_save_unmatched),
                        onAction = onSaveMissing,
                    )
                }
                items(unmatched, key = { it.id }) { row ->
                    UnmatchedRow(row = row, onFind = { onFindManually(row.id) })
                }
            }
        }

        ImportFooter(
            name = name,
            onNameChange = onNameChange,
            canSubmit = selectedCount > 0 && !submitting,
            onCreate = onCreate,
            onAddToExisting = onAddToExisting,
        )
    }
}

@Composable
private fun ImportSummary(matchedCount: Int, totalCount: Int, uncertainCount: Int) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.import_progress, matchedCount, totalCount),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { if (totalCount == 0) 0f else matchedCount.toFloat() / totalCount },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        if (uncertainCount > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.import_uncertain_note, uncertainCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (totalCount > 0 && matchedCount * 2 < totalCount) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(KitsuRadius.M),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Text(
                    text = stringResource(R.string.import_mostly_unmatched),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(title, Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(actionLabel) }
    }
}

/** A doubtful match says what the file asked for and offers to pick the right track instead. */
@Composable
private fun MatchedRow(row: ImportRow, onToggle: () -> Unit, onReplace: () -> Unit) {
    val track = row.track ?: return
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KitsuCheckbox(checked = row.included, onCheckedChange = { onToggle() })
        Column(modifier = Modifier.weight(1f)) {
            TrackListItem(track = track, onClick = onToggle, showDuration = true)
            if (row.isUncertain) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.import_uncertain) + " · " + row.match.entry.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    KitsuChip(
                        label = stringResource(R.string.import_pick_other),
                        selected = false,
                        onClick = onReplace,
                        icon = Lucide.drawable.lucide_ic_replace,
                        role = Role.Button,
                    )
                }
            }
        }
    }
}

@Composable
private fun UnmatchedRow(row: ImportRow, onFind: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.match.entry.label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            row.match.entry.album?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onFind) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_search),
                contentDescription = stringResource(R.string.import_find_manually),
            )
        }
    }
}

@Composable
private fun ImportFooter(
    name: String,
    onNameChange: (String) -> Unit,
    canSubmit: Boolean,
    onCreate: () -> Unit,
    onAddToExisting: () -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            KitsuTextField(
                value = name,
                onValueChange = onNameChange,
                label = stringResource(R.string.import_playlist_name),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onAddToExisting, enabled = canSubmit) {
                    Text(stringResource(R.string.import_add_to_existing), maxLines = 1)
                }
                Spacer(modifier = Modifier.weight(1f))
                Button(onClick = onCreate, enabled = canSubmit) {
                    Text(stringResource(R.string.import_create), maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualMatchSheet(
    query: String,
    results: List<Track>,
    onQueryChange: (String) -> Unit,
    onPick: (Track) -> Unit,
    onDismiss: () -> Unit,
) {
    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
            SheetTitle(stringResource(R.string.import_picker_title))
            Spacer(modifier = Modifier.height(12.dp))
            KitsuTextField(
                value = query,
                onValueChange = onQueryChange,
                label = stringResource(R.string.import_picker_hint),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider()
            if (results.isEmpty()) {
                CenteredMessage(stringResource(R.string.import_picker_nothing))
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(results, key = { it.id }) { track: Track ->
                        TrackListItem(track = track, onClick = { onPick(track) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredMessage(text: String, busy: Boolean = false) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                Spacer(modifier = Modifier.height(16.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
