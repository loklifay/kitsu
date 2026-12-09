package dev.loklifay.kitsu.ui.screens.playlists

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.playlist.PLAYLIST_MIME_TYPES
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.FieldButton
import dev.loklifay.kitsu.ui.components.common.FloatingSearchField
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.SectionLabel
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.pinnedLine
import dev.loklifay.kitsu.ui.components.common.rememberHideOnScroll
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.components.stats.statsPeriodLabel
import dev.loklifay.kitsu.ui.navigation.OnTabReselected
import dev.loklifay.kitsu.ui.navigation.encodeRouteArg
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetIndex
import dev.loklifay.kitsu.ui.screens.library.components.SortFilterSheet
import dev.loklifay.kitsu.ui.screens.library.components.SortOption
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistCoverArt
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistCoverArtFill
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistEditorSheet
import dev.loklifay.kitsu.ui.screens.playlists.components.SystemPlaylistKind
import dev.loklifay.kitsu.ui.screens.playlists.components.iconTint
import dev.loklifay.kitsu.ui.screens.playlists.components.playlistSubtitle
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.tileColumns
import dev.loklifay.kitsu.ui.viewmodels.PlaylistEvent
import dev.loklifay.kitsu.ui.viewmodels.PlaylistSortMode
import dev.loklifay.kitsu.ui.viewmodels.PlaylistViewModel
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import kotlinx.coroutines.flow.Flow
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistsScreen(
    onNavigateToSystemPlaylist: (systemType: String) -> Unit = {},
    onNavigateToPlaylistDetail: (playlistId: Long) -> Unit = {},
    onNavigateToSmartPlaylist: (playlistId: Long) -> Unit = {},
    onNavigateToSmartEditor: (playlistId: Long) -> Unit = {},
    onNavigateToAddTracks: (playlistId: Long) -> Unit = {},
    onNavigateToImport: (sourceUri: String) -> Unit = {},
    viewModel: PlaylistViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    trackActionsViewModel: TrackActionsViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val systemCounts by viewModel.systemPlaylistCounts.collectAsStateWithLifecycle()
    val topCount by viewModel.topOfPeriodCount.collectAsStateWithLifecycle()
    val topPeriod by viewModel.topPeriod.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val gridView by viewModel.gridView.collectAsStateWithLifecycle()
    // Typed text stays local: a round trip through the ViewModel's flow drops fast keystrokes.
    var query by rememberSaveable { mutableStateOf(viewModel.searchQuery.value) }
    BackHandler(enabled = query.isNotEmpty()) {
        query = ""
        viewModel.setSearchQuery("")
    }
    val artwork by viewModel.playlistArtwork.collectAsStateWithLifecycle()

    var showCreateMenu by remember { mutableStateOf(false) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var menuPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var systemExpanded by rememberSaveable { mutableStateOf(true) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? -> uri?.let { onNavigateToImport(encodeRouteArg(it.toString())) } }
    val startImport = { importLauncher.launch(PLAYLIST_MIME_TYPES) }

    PlaylistEventToasts(viewModel.events, onOpenPlaylist = onNavigateToPlaylistDetail)

    val listState = rememberLazyListState()
    OnTabReselected("playlists") { listState.animateScrollToItem(0) }
    val gridState = rememberLazyGridState()
    val alphabetBarMode = AlphabetBarMode.fromKey(
        settingsViewModel.appearancePreferences.collectAsStateWithLifecycle().value.alphabetBarMode,
    )
    // Only a name sort puts the rail's letters where it points, and the grid has no rail at all.
    val indexable = !gridView && sortMode == PlaylistSortMode.NAME
    val header = rememberHideOnScroll()
    val motion = currentMotion()

    // The rail follows the floating header and reaches the top once it has slid away.
    val animatedRailTop by animateDpAsState(
        targetValue = if (header.visible) HEADER_HEIGHT.dp else COLLAPSED_RAIL_TOP,
        animationSpec = motion.spec(spring(stiffness = Spring.StiffnessMedium)),
        label = "rail_top_padding",
    )
    LaunchedEffect(gridView, listState, gridState) {
        snapshotFlow {
            if (gridView) {
                gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
            } else {
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            }
        }.collect { header.atTop = it }
    }

    val systemSection: @Composable () -> Unit = {
        SystemPlaylistSection(
            expanded = systemExpanded,
            onToggle = { systemExpanded = !systemExpanded },
            count = { kind ->
                when (kind) {
                    SystemPlaylistKind.FAVORITES -> systemCounts.favorites
                    SystemPlaylistKind.RECENTLY_PLAYED -> systemCounts.recentlyPlayed
                    SystemPlaylistKind.MOST_PLAYED -> systemCounts.mostPlayed
                    SystemPlaylistKind.RECENTLY_ADDED -> systemCounts.recentlyAdded
                    SystemPlaylistKind.TOP_OF_PERIOD -> topCount
                }
            },
            topPeriodLabel = statsPeriodLabel(topPeriod),
            onOpen = { onNavigateToSystemPlaylist(it.key) },
        )
    }

    val openPlaylist: (Playlist) -> Unit = { playlist ->
        if (playlist.isSmart) onNavigateToSmartPlaylist(playlist.id) else onNavigateToPlaylistDetail(playlist.id)
    }
    val emptyContent: @Composable () -> Unit = {
        if (query.isNotBlank()) {
            NoResultsState(query = query)
        } else {
            EmptyPlaylists(onCreate = { showCreateSheet = true }, onImport = startImport)
        }
    }

    val bottomPadding = LocalBottomOverlayPadding.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(header.connection),
    ) {
        if (gridView) {
            LazyVerticalGrid(
                state = gridState,
                columns = tileColumns(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = GRID_SIDE_PADDING,
                    end = GRID_SIDE_PADDING,
                    top = HEADER_HEIGHT.dp,
                    bottom = bottomPadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    // Same width as in the list: the sections pad themselves, the grid's padding is for tiles.
                    Column(modifier = Modifier.bleedHorizontally(GRID_SIDE_PADDING)) {
                        systemSection()
                        SectionHeader(stringResource(R.string.playlist_user), playlists.size)
                    }
                }
                items(playlists, key = { it.id }) { playlist ->
                    PlaylistGridCard(
                        playlist = playlist,
                        artworkUris = artwork[playlist.id].orEmpty(),
                        onClick = { openPlaylist(playlist) },
                        onLongClick = { menuPlaylist = playlist },
                    )
                }
                if (playlists.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { emptyContent() }
                }
            }
        } else {
            PlaylistList(
                playlists = playlists,
                artwork = artwork,
                listState = listState,
                reorderable = sortMode == PlaylistSortMode.CUSTOM && query.isBlank(),
                contentPadding = PaddingValues(top = HEADER_HEIGHT.dp, bottom = bottomPadding + FAB_CLEARANCE),
                header = {
                    Column {
                        systemSection()
                        SectionHeader(stringResource(R.string.playlist_user), playlists.size)
                    }
                },
                emptyContent = emptyContent,
                onClick = openPlaylist,
                onMenu = { menuPlaylist = it },
                onOrderChange = viewModel::savePlaylistOrder,
            )
        }

        AlphabetIndex(
            items = playlists,
            listState = listState,
            label = Playlist::name.takeIf { indexable },
            mode = alphabetBarMode,
            topPadding = animatedRailTop,
            leadingItems = PLAYLIST_LIST_HEADER_ITEMS,
            onLetterChange = trackActionsViewModel::selectionFeedback,
            modifier = Modifier.align(Alignment.CenterEnd),
        )

        AnimatedVisibility(
            visible = header.visible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = motion.enter(
                slideInVertically(
                    initialOffsetY = { -it },
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                ) + fadeIn(),
            ),
            exit = motion.exit(
                slideOutVertically(
                    targetOffsetY = { -it },
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                ) + fadeOut(),
            ),
        ) {
            PlaylistsHeader(
                query = query,
                onQueryChange = {
                    query = it
                    viewModel.setSearchQuery(it)
                },
                sortMode = sortMode,
                onSortSelect = viewModel::setSortMode,
                gridView = gridView,
                onToggleView = { viewModel.setGridView(!gridView) },
            )
        }

        FloatingActionButton(
            onClick = { showCreateMenu = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = if (indexable) FAB_END_PADDING_WITH_RAIL else 16.dp, bottom = bottomPadding + 16.dp),
        ) {
            Icon(lucide(Lucide.drawable.lucide_ic_plus), contentDescription = stringResource(R.string.playlist_create))
        }
    }

    PlaylistMenuHost(
        menuFor = menuPlaylist,
        onDismissMenu = { menuPlaylist = null },
        onAddTracks = onNavigateToAddTracks,
        onEditRules = onNavigateToSmartEditor,
    )

    if (showCreateMenu) {
        CreatePlaylistSheet(
            onDismiss = { showCreateMenu = false },
            onCreatePlaylist = { showCreateSheet = true },
            onCreateSmart = { onNavigateToSmartEditor(0L) },
            onImport = startImport,
        )
    }

    if (showCreateSheet) {
        PlaylistEditorSheet(
            title = stringResource(R.string.playlist_new),
            confirmText = stringResource(R.string.action_create),
            onDismiss = { showCreateSheet = false },
            onConfirm = { name, description, cover, icon ->
                showCreateSheet = false
                viewModel.createPlaylist(name, description, cover, icon)
            },
        )
    }
}

/** Reports every playlist event; exhaustive on purpose so a new event cannot be swallowed by an `else`. */
@Composable
fun PlaylistEventToasts(events: Flow<PlaylistEvent>, onOpenPlaylist: (Long) -> Unit = {}) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val openConverted by rememberUpdatedState(onOpenPlaylist)
    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is PlaylistEvent.PlaylistCreated ->
                    ToastManager.show(
                        resources.getString(R.string.playlist_created, event.name),
                        ToastType.SUCCESS,
                    )

                is PlaylistEvent.Converted -> {
                    ToastManager.show(resources.getString(R.string.playlist_created, event.name), ToastType.SUCCESS)
                    openConverted(event.id)
                }

                is PlaylistEvent.ExportSuccess -> context.showToast(R.string.playlist_export_success, ToastType.SUCCESS)

                is PlaylistEvent.CoverUpdated -> context.showToast(R.string.cover_updated, ToastType.SUCCESS)

                is PlaylistEvent.CoverFailed -> context.showToast(R.string.cover_failed, ToastType.ERROR)

                is PlaylistEvent.ShortcutUnsupported ->
                    context.showToast(R.string.playlist_shortcut_unsupported, ToastType.WARNING)

                is PlaylistEvent.Error -> context.showToast(event.messageRes, ToastType.ERROR)
            }
        }
    }
}

@Composable
private fun PlaylistsHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    sortMode: PlaylistSortMode,
    onSortSelect: (PlaylistSortMode) -> Unit,
    gridView: Boolean,
    onToggleView: () -> Unit,
) {
    var showSortMenu by remember { mutableStateOf(false) }
    val sortOptions = PlaylistSortMode.entries.map { SortOption(it, sortModeLabel(it), sortModeIcon(it)) }

    FloatingSearchField(
        query = query,
        onQueryChange = onQueryChange,
        placeholder = stringResource(R.string.playlist_search_hint),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 6.dp),
    ) {
        FieldButton(
            icon = sortModeIcon(sortMode),
            contentDescription = stringResource(R.string.action_sort) + ": " + sortModeLabel(sortMode),
            active = showSortMenu,
            onClick = { showSortMenu = true },
        )
        FieldButton(
            icon = if (gridView) Lucide.drawable.lucide_ic_list_music else Lucide.drawable.lucide_ic_layout_grid,
            contentDescription = stringResource(R.string.action_view_mode),
            onClick = onToggleView,
        )
    }
    if (showSortMenu) {
        SortFilterSheet(
            title = stringResource(R.string.sort_by),
            options = sortOptions,
            selectedMode = sortMode,
            onSelect = onSortSelect,
            onDismiss = { showSortMenu = false },
        )
    }
}

@Composable
private fun PlaylistList(
    playlists: List<Playlist>,
    artwork: Map<Long, List<String>>,
    listState: LazyListState,
    reorderable: Boolean,
    contentPadding: PaddingValues,
    header: @Composable () -> Unit,
    emptyContent: @Composable () -> Unit,
    onClick: (Playlist) -> Unit,
    onMenu: (Playlist) -> Unit,
    onOrderChange: (List<Long>) -> Unit,
) {
    val items = remember(playlists) { playlists.toMutableStateList() }
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = from.index - PLAYLIST_LIST_HEADER_ITEMS
        val toIndex = to.index - PLAYLIST_LIST_HEADER_ITEMS
        if (fromIndex in items.indices && toIndex in items.indices) {
            items.apply { add(toIndex, removeAt(fromIndex)) }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "header") { header() }

        items(items, key = { it.id }) { playlist ->
            ReorderableItem(reorderState, key = playlist.id) { isDragging ->
                val elevation by animateDpAsState(if (isDragging) 6.dp else 0.dp, label = "playlist_drag")
                PlaylistRow(
                    playlist = playlist,
                    artworkUris = artwork[playlist.id].orEmpty(),
                    onClick = { onClick(playlist) },
                    onMenu = { onMenu(playlist) },
                    modifier = Modifier
                        .shadow(elevation)
                        .background(MaterialTheme.colorScheme.surface),
                    dragHandle = if (reorderable) {
                        {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .draggableHandle(onDragStopped = { onOrderChange(items.map { it.id }) })
                                    .clearAndSetSemantics {},
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    lucide(Lucide.drawable.lucide_ic_grip_vertical),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        }

        if (playlists.isEmpty()) {
            item(key = "empty") { emptyContent() }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistRow(
    playlist: Playlist,
    artworkUris: List<String>,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandle: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onMenu,
                onLongClickLabel = stringResource(R.string.action_more),
            )
            .padding(start = if (dragHandle != null) 4.dp else 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dragHandle?.invoke()
        PlaylistCoverArt(playlist = playlist, size = 56.dp, cornerRadius = KitsuRadius.TILE, artworkUris = artworkUris)
        Spacer(modifier = Modifier.width(14.dp))
        val titleStyle = MaterialTheme.typography.bodyLarge
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.pinnedLine(titleStyle),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (playlist.isPinned) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_pin),
                        contentDescription = stringResource(R.string.playlist_pinned),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(14.dp)
                            .rotate(PIN_ROTATION),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = playlist.name,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (playlist.isSmart) {
                    Spacer(modifier = Modifier.width(8.dp))
                    SmartBadge()
                }
            }
            val subtitleStyle = MaterialTheme.typography.bodySmall
            Text(
                text = playlistSubtitle(playlist),
                style = subtitleStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.pinnedLine(subtitleStyle),
            )
        }
        IconButton(onClick = onMenu) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                contentDescription = stringResource(R.string.action_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistGridCard(
    playlist: Playlist,
    artworkUris: List<String>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.L))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(R.string.action_more),
            )
            .padding(bottom = 8.dp),
    ) {
        Box {
            PlaylistCoverArtFill(playlist = playlist, cornerRadius = KitsuRadius.L, artworkUris = artworkUris)
            if (playlist.isPinned) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_pin),
                    contentDescription = stringResource(R.string.playlist_pinned),
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(16.dp)
                        .rotate(PIN_ROTATION),
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        val titleStyle = MaterialTheme.typography.bodyMedium
        val subtitleStyle = MaterialTheme.typography.bodySmall
        Row(
            modifier = Modifier.pinnedLine(titleStyle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = playlist.name,
                style = titleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (playlist.isSmart) {
                Spacer(modifier = Modifier.width(6.dp))
                SmartBadge()
            }
        }
        Text(
            text = playlistSubtitle(playlist),
            style = subtitleStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pinnedLine(subtitleStyle),
        )
    }
}

@Composable
private fun SmartBadge() {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.S),
        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_sparkles),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(12.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.playlist_smart_singular),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

/** The app's own playlists as cards, or tiles on one row in a wide window, under a collapsible heading. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemPlaylistSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    count: (SystemPlaylistKind) -> Int,
    topPeriodLabel: String,
    onOpen: (SystemPlaylistKind) -> Unit,
) {
    val motion = currentMotion()
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        animationSpec = motion.spec(spring()),
        label = "system_chevron",
    )
    val stateLabel = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = stateLabel }
                .padding(horizontal = 16.dp)
                .padding(top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel(stringResource(R.string.playlist_system), Modifier.weight(1f))
            Icon(
                lucide(Lucide.drawable.lucide_ic_chevron_down),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(chevron),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = motion.enter(expandVertically() + fadeIn()),
            exit = motion.exit(shrinkVertically() + fadeOut()),
        ) {
            if (LocalWideLayout.current) {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = SystemPlaylistKind.entries.size,
                ) {
                    SystemPlaylistKind.entries.forEach { kind ->
                        SystemPlaylistTile(
                            kind = kind,
                            count = count(kind),
                            subtitle = if (kind == SystemPlaylistKind.TOP_OF_PERIOD) topPeriodLabel else null,
                            onClick = { onOpen(kind) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxRowHeight(),
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SystemPlaylistKind.entries.forEach { kind ->
                        SystemPlaylistCard(
                            kind = kind,
                            count = count(kind),
                            subtitle = if (kind == SystemPlaylistKind.TOP_OF_PERIOD) topPeriodLabel else null,
                            onClick = { onOpen(kind) },
                        )
                    }
                }
            }
        }
    }
}

/** A low full-width card: the playlist's icon in its own colour, the title, and the track count at the end. */
@Composable
private fun SystemPlaylistCard(kind: SystemPlaylistKind, count: Int, subtitle: String?, onClick: () -> Unit) {
    val tint = kind.iconTint
    Surface(
        shape = RoundedCornerShape(KitsuRadius.L),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(KitsuRadius.TILE))
                    .background(tint.copy(alpha = CARD_ICON_BACKGROUND_ALPHA)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(lucide(kind.icon), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(kind.title),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = pluralStringResource(R.plurals.tracks_count, count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SystemPlaylistTile(
    kind: SystemPlaylistKind,
    count: Int,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = kind.iconTint
    val countText = pluralStringResource(R.plurals.tracks_count, count, count)
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XL),
        color = tint.copy(alpha = TILE_TINT_ALPHA).compositeOver(MaterialTheme.colorScheme.surfaceContainerLow),
        onClick = onClick,
        modifier = modifier.heightIn(min = TILE_MIN_HEIGHT),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(lucide(kind.icon), contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(kind.title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (subtitle != null) "$subtitle · $countText" else countText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(title, Modifier.weight(1f))
        if (count != null) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyPlaylists(onCreate: () -> Unit, onImport: () -> Unit) {
    EmptyState(
        icon = lucide(Lucide.drawable.lucide_ic_list_music),
        title = stringResource(R.string.empty_playlists_title),
        message = stringResource(R.string.empty_playlists),
    ) {
        EmptyStateAction(
            label = stringResource(R.string.playlist_create),
            onClick = onCreate,
            icon = Lucide.drawable.lucide_ic_plus,
        )
        EmptyStateAction(
            label = stringResource(R.string.action_import),
            onClick = onImport,
            icon = Lucide.drawable.lucide_ic_download,
            primary = false,
        )
    }
}

/** What the "+" offers: the three ways a playlist comes into being, each saying what it makes. */
@Composable
private fun CreatePlaylistSheet(
    onDismiss: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onCreateSmart: () -> Unit,
    onImport: () -> Unit,
) {
    val closing: (() -> Unit) -> () -> Unit = { action ->
        {
            onDismiss()
            action()
        }
    }
    ActionSheet(
        onDismiss = onDismiss,
        header = { SheetTitle(stringResource(R.string.playlist_create)) },
    ) {
        ActionGroup {
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_list_music),
                label = stringResource(R.string.playlist_new),
                subtitle = stringResource(R.string.playlist_new_desc),
                onClick = closing(onCreatePlaylist),
            )
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_sparkles),
                label = stringResource(R.string.smart_new),
                subtitle = stringResource(R.string.smart_new_desc),
                onClick = closing(onCreateSmart),
            )
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_download),
                label = stringResource(R.string.action_import),
                subtitle = stringResource(R.string.playlist_import_desc),
                onClick = closing(onImport),
            )
        }
    }
}

@Composable
private fun sortModeLabel(mode: PlaylistSortMode): String = stringResource(
    when (mode) {
        PlaylistSortMode.CUSTOM -> R.string.playlist_sort_custom
        PlaylistSortMode.NAME -> R.string.playlist_sort_name
        PlaylistSortMode.RECENT -> R.string.playlist_sort_recent
        PlaylistSortMode.CREATED -> R.string.playlist_sort_created
        PlaylistSortMode.TRACK_COUNT -> R.string.playlist_sort_track_count
    },
)

@DrawableRes
private fun sortModeIcon(mode: PlaylistSortMode): Int = when (mode) {
    PlaylistSortMode.CUSTOM -> Lucide.drawable.lucide_ic_grip_vertical
    PlaylistSortMode.NAME -> Lucide.drawable.lucide_ic_arrow_down_a_z
    PlaylistSortMode.RECENT -> Lucide.drawable.lucide_ic_history
    PlaylistSortMode.CREATED -> Lucide.drawable.lucide_ic_calendar_plus
    PlaylistSortMode.TRACK_COUNT -> Lucide.drawable.lucide_ic_hash
}

private const val PIN_ROTATION = 45f
private const val TILE_TINT_ALPHA = 0.2f
private const val CARD_ICON_BACKGROUND_ALPHA = 0.18f
private val GRID_SIDE_PADDING = 16.dp

/** Widens the content by [bleed] on both sides, past the padding of the lazy layout it sits in. */
private fun Modifier.bleedHorizontally(bleed: Dp): Modifier = layout { measurable, constraints ->
    val extra = (bleed * 2).roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra),
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}
private val TILE_MIN_HEIGHT = 104.dp

/** Height the floating header occupies, used as the lists' top content padding. */
private const val HEADER_HEIGHT = 58

/** Clears the alphabet rail when it is on screen. */
private val FAB_END_PADDING_WITH_RAIL = 48.dp

/** Keeps the last row's "more" button clear of the create button. */
private val FAB_CLEARANCE = 72.dp

/** What is left above the rail once the floating header has slid away. */
private val COLLAPSED_RAIL_TOP = 8.dp

/** Items `PlaylistList` puts before the rows; the alphabet rail and the reorder callback both count from it. */
private const val PLAYLIST_LIST_HEADER_ITEMS = 1
