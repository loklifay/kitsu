package dev.loklifay.kitsu.ui.screens.playlists

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.AppBarTitle
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.clearTextTrailing
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.screens.library.components.TrackListItem
import dev.loklifay.kitsu.ui.screens.library.components.TrackRowPlaceholder
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.AddSource
import dev.loklifay.kitsu.ui.viewmodels.AddTracksContent
import dev.loklifay.kitsu.ui.viewmodels.AddTracksViewModel
import dev.loklifay.kitsu.ui.viewmodels.GroupType
import dev.loklifay.kitsu.ui.viewmodels.TrackGroup
import dev.loklifay.kitsu.ui.viewmodels.rememberNoTracksToast

/**
 * Track picker for a playlist. Tracks already in it stay selectable;
 * back leaves a group, then the selection, then the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTracksScreen(
    playlistId: Long,
    onNavigateBack: () -> Unit = {},
    viewModel: AddTracksViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) { viewModel.init(playlistId) }

    val content by viewModel.content.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val source by viewModel.source.collectAsStateWithLifecycle()
    val openGroup by viewModel.openGroup.collectAsStateWithLifecycle()
    // Typed text stays local: a round trip through the ViewModel's flow drops fast keystrokes.
    // Opening a group clears the query, so the field restarts with it.
    var query by rememberSaveable(openGroup) { mutableStateOf(viewModel.query.value) }
    val existing by viewModel.existingTrackIds.collectAsStateWithLifecycle()
    val adding by viewModel.adding.collectAsStateWithLifecycle()
    val noTracks = rememberNoTracksToast()
    val resources = LocalResources.current

    val pages = viewModel.pages.collectAsLazyPagingItems()
    val visibleIds = (content as? AddTracksContent.Tracks)?.order?.ids?.asList().orEmpty()
    val allVisibleSelected = remember(visibleIds, selected) {
        visibleIds.isNotEmpty() && visibleIds.all { it in selected }
    }

    BackHandler(enabled = openGroup != null || selected.isNotEmpty()) {
        if (openGroup != null) viewModel.openGroup(null) else viewModel.clearSelection()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    AppBarTitle(
                        title = stringResource(R.string.playlist_add_tracks),
                        subtitle = when {
                            selected.isEmpty() -> null

                            visibleIds.isNotEmpty() ->
                                stringResource(R.string.selection_selected_of, selected.size, visibleIds.size)

                            else -> stringResource(R.string.selection_selected, selected.size)
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { if (openGroup != null) viewModel.openGroup(null) else onNavigateBack() }) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (visibleIds.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                if (allVisibleSelected) {
                                    viewModel.deselectAll(visibleIds)
                                } else {
                                    viewModel.selectAll(visibleIds)
                                }
                            },
                        ) {
                            Icon(
                                imageVector = if (allVisibleSelected) {
                                    lucide(Lucide.drawable.lucide_ic_square_dashed)
                                } else {
                                    lucide(Lucide.drawable.lucide_ic_check_check)
                                },
                                contentDescription = if (allVisibleSelected) {
                                    stringResource(R.string.selection_clear_all)
                                } else {
                                    stringResource(R.string.selection_select_all)
                                },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (selected.isNotEmpty()) {
                val undoLabel = stringResource(R.string.action_undo)
                ExtendedFloatingActionButton(
                    onClick = {
                        viewModel.addSelected(playlistId) { count, undo ->
                            if (undo == null) {
                                noTracks()
                            } else {
                                ToastManager.undoable(
                                    resources.getQuantityString(R.plurals.playlist_tracks_added_count, count, count),
                                    undoLabel,
                                    onUndo = undo,
                                )
                                if (viewModel.selected.value.isEmpty()) onNavigateBack()
                            }
                        }
                    },
                    icon = {
                        if (adding) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(lucide(Lucide.drawable.lucide_ic_list_checks), contentDescription = null)
                        }
                    },
                    text = { Text(stringResource(R.string.playlist_add_selected, selected.size)) },
                    modifier = Modifier.padding(bottom = LocalBottomOverlayPadding.current),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            KitsuTextField(
                value = query,
                onValueChange = {
                    query = it
                    viewModel.setQuery(it)
                },
                placeholder = stringResource(R.string.library_search_placeholder),
                leadingIcon = lucide(Lucide.drawable.lucide_ic_search),
                trailingIcon = clearTextTrailing(query) {
                    query = ""
                    viewModel.setQuery("")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )

            if (openGroup == null) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(AddSource.entries.toList()) { entry ->
                        KitsuChip(
                            label = sourceLabel(entry),
                            selected = source == entry,
                            onClick = { viewModel.setSource(entry) },
                            icon = sourceIcon(entry),
                            role = Role.RadioButton,
                        )
                    }
                }
            } else {
                Text(
                    text = openGroup?.title.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            val listPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current + FAB_CLEARANCE)
            when (val state = content) {
                null -> Unit

                is AddTracksContent.Tracks -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = listPadding,
                ) {
                    items(
                        count = pages.itemCount,
                        key = pages.itemKey(TrackEntry::key),
                        contentType = pages.itemContentType { "track" },
                    ) { index ->
                        when (val entry = pages[index]) {
                            is TrackEntry.Row -> {
                                val track = entry.track
                                TrackListItem(
                                    track = track,
                                    onClick = { viewModel.toggle(track.id) },
                                    onLongClick = { viewModel.toggle(track.id) },
                                    isSelected = track.id in selected,
                                    trailing = if (track.id in existing) {
                                        { AlreadyAddedMark() }
                                    } else {
                                        null
                                    },
                                )
                            }

                            is TrackEntry.Header, is TrackEntry.Gone -> Unit

                            null -> TrackRowPlaceholder()
                        }
                    }
                    if (state.order.size == 0) {
                        item { NoResultsState(query = query) }
                    }
                }

                is AddTracksContent.Groups -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = listPadding,
                ) {
                    items(state.groups, key = { it.ref.type.name + it.ref.id + it.ref.key }) { group ->
                        GroupRow(
                            group = group,
                            onOpen = { viewModel.openGroup(group.ref) },
                            onSelectAll = { viewModel.selectGroup(group.ref) },
                        )
                    }
                    if (state.groups.isEmpty()) {
                        item { NoResultsState(query = query) }
                    }
                }
            }
        }
    }
}

/** A quiet tick on a row whose track the playlist already holds; picking it adds it a second time. */
@Composable
private fun AlreadyAddedMark() {
    Row(
        modifier = Modifier
            .padding(end = 8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            lucide(Lucide.drawable.lucide_ic_check),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(12.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.playlist_already_added),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
        )
    }
}

@Composable
private fun GroupRow(group: TrackGroup, onOpen: () -> Unit, onSelectAll: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(KitsuRadius.M))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (group.artworkUri != null) {
                AsyncImage(
                    model = group.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = lucide(groupIcon(group.ref.type)),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOf(
                    group.subtitle,
                    pluralStringResource(R.plurals.tracks_count, group.trackCount, group.trackCount),
                ).filter { it.isNotBlank() }.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onSelectAll) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_check_check),
                contentDescription = stringResource(R.string.selection_select_all),
            )
        }
    }
}

@DrawableRes
private fun groupIcon(type: GroupType): Int = when (type) {
    GroupType.ALBUM -> Lucide.drawable.lucide_ic_disc_3
    GroupType.ARTIST -> Lucide.drawable.lucide_ic_user
    GroupType.FOLDER -> Lucide.drawable.lucide_ic_folder
    GroupType.GENRE -> Lucide.drawable.lucide_ic_guitar
}

@DrawableRes
private fun sourceIcon(source: AddSource): Int = when (source) {
    AddSource.TRACKS -> Lucide.drawable.lucide_ic_music
    AddSource.FAVORITES -> Lucide.drawable.lucide_ic_heart
    AddSource.RECENT -> Lucide.drawable.lucide_ic_badge_plus
    AddSource.ALBUMS -> Lucide.drawable.lucide_ic_disc_3
    AddSource.ARTISTS -> Lucide.drawable.lucide_ic_user
    AddSource.FOLDERS -> Lucide.drawable.lucide_ic_folder
    AddSource.GENRES -> Lucide.drawable.lucide_ic_guitar
}

@Composable
private fun sourceLabel(source: AddSource): String = stringResource(
    when (source) {
        AddSource.TRACKS -> R.string.tab_tracks
        AddSource.FAVORITES -> R.string.playlist_favorites
        AddSource.RECENT -> R.string.playlist_recently_added
        AddSource.ALBUMS -> R.string.tab_albums
        AddSource.ARTISTS -> R.string.tab_artists
        AddSource.FOLDERS -> R.string.tab_folders
        AddSource.GENRES -> R.string.tab_genres
    },
)

/** Enough for the extended FAB to clear the last row. */
private val FAB_CLEARANCE = 68.dp
