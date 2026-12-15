package dev.loklifay.kitsu.ui.screens.playlists

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.PlaylistTrackOrder
import dev.loklifay.kitsu.domain.model.PlaylistTrackSort
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.shuffledCopy
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.SwipeActionBackground
import dev.loklifay.kitsu.ui.components.common.ToastCategory
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.clearTextTrailing
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.navigation.ScrollToRequestedTrack
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.screens.library.components.COLLECTION_COVER_SIZE
import dev.loklifay.kitsu.ui.screens.library.components.CollectionHeader
import dev.loklifay.kitsu.ui.screens.library.components.JumpToCurrentButton
import dev.loklifay.kitsu.ui.screens.library.components.PaneBoundTitle
import dev.loklifay.kitsu.ui.screens.library.components.SortFilterSheet
import dev.loklifay.kitsu.ui.screens.library.components.SortOption
import dev.loklifay.kitsu.ui.screens.library.components.SortSheetAction
import dev.loklifay.kitsu.ui.screens.library.components.TrackListItem
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.TrackRowPlaceholder
import dev.loklifay.kitsu.ui.screens.library.components.TrackScreenDialogs
import dev.loklifay.kitsu.ui.screens.library.components.TrackSelectionBar
import dev.loklifay.kitsu.ui.screens.library.components.rememberTrackScreenActions
import dev.loklifay.kitsu.ui.screens.library.components.resumeFraction
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistCoverArt
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlaylistDetailViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlaylistViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import dev.loklifay.kitsu.util.formatDuration
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** A regular playlist that may hold the whole library: order read in SQL, rows paged; a drag writes on lift. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    onNavigateBack: () -> Unit = {},
    navigation: TrackNavigation = TrackNavigation.NONE,
    onNavigateToAddTracks: (Long) -> Unit = {},
    onNavigateToPlaylist: (Long) -> Unit = {},
    viewModel: PlaylistDetailViewModel = hiltViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
    trackActionsViewModel: TrackActionsViewModel = hiltViewModel(),
) {
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val sortOrder by viewModel.trackOrder.collectAsStateWithLifecycle()
    val order by viewModel.order.collectAsStateWithLifecycle()
    val pages = viewModel.pages.collectAsLazyPagingItems()
    val selectedEntryIds by viewModel.selectedEntryIds.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val artwork by playlistViewModel.playlistArtwork.collectAsStateWithLifecycle()
    // Neither is read here: the screen follows only which track plays, and the position and length
    // are read inside the playing row, so a play/pause or a position tick recomposes that row alone.
    val playbackState = playerViewModel.uiState.collectAsStateWithLifecycle()
    val positionMsState = playerViewModel.positionMs.collectAsStateWithLifecycle()
    val currentTrackId by remember { derivedStateOf { playbackState.value.currentTrack?.id } }
    val resumePoints by trackActionsViewModel.resumePoints.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val playbackSource = PlaybackSource.playlist(playlistId)

    // The field owns its text; the ViewModel gets each change one-way, and a rotation seeds it back.
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { viewModel.setFilter(query) }
    val onQueryChange: (String) -> Unit = {
        query = it
        viewModel.setFilter(it)
    }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    // A track can sit in a playlist twice; the menu acts on the entry it was opened from.
    var menuEntryId by remember { mutableStateOf<Long?>(null) }
    var menuPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }

    val selectionMode = selectedEntryIds.isNotEmpty()
    BackHandler(enabled = selectionMode, onBack = viewModel::clearSelection)

    var drag by remember { mutableStateOf<PlaylistEntryDrag?>(null) }
    // A dropped move is drawn until the order it writes arrives; while the finger is down, a new order
    // from some other write waits, so the row under it does not jump.
    LaunchedEffect(order) {
        drag?.let { if (!it.held && it.base !== order) drag = null }
    }
    val shown = drag?.base ?: order
    val shownCount = shown?.size ?: 0
    val dragEnabled = sortOrder.sort == PlaylistTrackSort.CUSTOM && query.isBlank() && !selectionMode

    // Rows found by entry rather than by position: right after a move the pages may still be the
    // previous order's, and an entry keeps its row wherever it went.
    val loadedRows by remember(pages) {
        derivedStateOf {
            pages.itemSnapshotList.items.filterIsInstance<TrackEntry.Row>().associateBy { it.entryId }
        }
    }

    val wideLayout = LocalWideLayout.current
    var headerPaneRight by remember { mutableFloatStateOf(0f) }
    val leadingItems = if (wideLayout) 0 else 1
    val lazyListState = rememberLazyListState()
    val reorderableLazyListState = rememberReorderableLazyListState(lazyListState) { from, to ->
        val base = drag?.base ?: order ?: return@rememberReorderableLazyListState
        val toRow = to.index - leadingItems
        if (toRow !in 0 until base.size) return@rememberReorderableLazyListState
        drag = drag?.copy(to = toRow) ?: PlaylistEntryDrag(base, from = from.index - leadingItems, to = toRow)
    }
    val dropDrag: () -> Unit = {
        val dropped = drag
        val move = dropped?.move()
        if (move == null) {
            drag = null
        } else {
            viewModel.moveEntry(move.entryId, move.anchorEntryId, move.after)
            drag = dropped.copy(held = false)
        }
    }

    val moveUpLabel = stringResource(R.string.queue_move_up)
    val moveDownLabel = stringResource(R.string.queue_move_down)
    val moveEntry: (Int, Int) -> Unit = { from, to ->
        order?.let { PlaylistEntryDrag(it, from, to).move() }?.let {
            viewModel.moveEntry(it.entryId, it.anchorEntryId, it.after)
        }
    }

    val currentIndex = remember(shown, currentTrackId) { currentTrackId?.let { shown?.rowOf(it) } ?: -1 }
    ScrollToRequestedTrack(lazyListState, currentTrackId, currentIndex, shownCount)
    val jumpTarget by rememberUpdatedState(currentIndex to shownCount)
    val goToPlaying: () -> Unit = {
        val (index, count) = jumpTarget
        if (index >= 0) scope.launch { lazyListState.scrollToTrackRow(index, count) }
    }

    val removedMessage = stringResource(R.string.playlist_track_removed)
    val undoLabel = stringResource(R.string.action_undo)
    val removeWithUndo: (Collection<Long>) -> Unit = { entryIds ->
        viewModel.removeEntries(entryIds) { restore -> ToastManager.undoable(removedMessage, undoLabel) { restore() } }
    }
    val playNextMessage = pluralStringResource(R.plurals.collection_play_next, 1, 1)
    val playNext: (Track) -> Unit = { track ->
        playerViewModel.playNext(track) { sent ->
            if (sent) ToastManager.show(playNextMessage, ToastType.SUCCESS, category = ToastCategory.CONFIRMATION)
        }
    }
    val playFrom: (Int) -> Unit = { row -> order?.let { playerViewModel.playOrder(it.ids, row, playbackSource) } }

    val trackActions = rememberTrackScreenActions(
        onPlayNow = { track ->
            val current = order
            val row = current?.entryIds?.indexOf(menuEntryId ?: -1)?.takeIf { it >= 0 } ?: current?.rowOf(track.id)
            row?.takeIf { it >= 0 }?.let(playFrom)
        },
        navigation = navigation,
        // In a playlist the destructive action drops the entry, it never touches the file.
        onRemoveFromPlaylist = { menuEntryId?.let { removeWithUndo(listOf(it)) } },
    )

    PlaylistEventToasts(playlistViewModel.events, onOpenPlaylist = onNavigateToPlaylist)

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        PaneBoundTitle(
                            title = playlist?.name ?: stringResource(R.string.nav_playlists),
                            paneRight = headerPaneRight.takeIf { wideLayout && it > 0f },
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                lucide(Lucide.drawable.lucide_ic_arrow_left),
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            searchVisible = !searchVisible
                            if (!searchVisible) onQueryChange("")
                        }) {
                            Icon(
                                imageVector = if (searchVisible) {
                                    lucide(Lucide.drawable.lucide_ic_x)
                                } else {
                                    lucide(Lucide.drawable.lucide_ic_search)
                                },
                                contentDescription = stringResource(R.string.action_search),
                            )
                        }
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(
                                lucide(trackSortIcon(sortOrder.sort)),
                                contentDescription = stringResource(R.string.action_sort) + ": " +
                                    trackSortLabel(sortOrder.sort),
                            )
                        }
                        IconButton(onClick = { menuPlaylist = playlist }, enabled = playlist != null) {
                            Icon(
                                lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                                contentDescription = stringResource(R.string.action_more),
                            )
                        }
                    },
                )

                val allSelected = remember(order, selectedEntryIds) {
                    val entries = order?.entryIds
                    entries != null && entries.isNotEmpty() && entries.all { it in selectedEntryIds }
                }
                TrackSelectionBar(
                    selection = selection,
                    allSelected = allSelected,
                    onSelectAll = viewModel::selectAllShown,
                    onClear = viewModel::clearSelection,
                    source = playbackSource,
                    onRemoveFromPlaylist = { removeWithUndo(viewModel.selectedEntries()) },
                )

                AnimatedVisibility(
                    visible = searchVisible,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    KitsuTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = stringResource(R.string.playlist_search_tracks),
                        leadingIcon = lucide(Lucide.drawable.lucide_ic_search),
                        trailingIcon = clearTextTrailing(query) { onQueryChange("") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        },
        floatingActionButton = {
            JumpToCurrentButton(
                listState = lazyListState,
                key = shown?.entryIds?.getOrNull(currentIndex),
                index = currentIndex,
                count = shownCount,
                modifier = Modifier.padding(bottom = LocalBottomOverlayPadding.current),
            )
        },
    ) { innerPadding ->
        val goToPlayingLabel = stringResource(R.string.playlist_go_to_playing)
        val header: @Composable () -> Unit = {
            PlaylistDetailHeader(
                playlist = playlist,
                artworkUris = artwork[playlistId].orEmpty().take(HEADER_ARTWORK_TILES),
                onPlayAll = { playFrom(0) },
                onShuffle = {
                    order?.takeIf { it.size > 0 }?.let {
                        playerViewModel.playOrder(it.ids.shuffledCopy(), 0, playbackSource)
                    }
                },
                onAddTracks = { onNavigateToAddTracks(playlistId) },
                onCoverClick = { menuPlaylist = playlist },
                modifier = Modifier.doubleTapToPlaying(goToPlayingLabel, goToPlaying),
            )
        }

        val list: @Composable (Modifier) -> Unit = { listModifier ->
            LazyColumn(
                state = lazyListState,
                modifier = listModifier,
                contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current),
            ) {
                if (!wideLayout) item(key = "header") { header() }

                val entries = shown?.entryIds
                if (shown != null && entries != null) {
                    items(
                        count = shown.size,
                        key = { index -> entries[drag?.sourceOf(index) ?: index] },
                        contentType = { "track" },
                    ) { index ->
                        val source = drag?.sourceOf(index) ?: index
                        val entryId = entries[source]
                        // Asked by position so Paging loads around it; trusted only if it is this entry.
                        val paged = if (source < pages.itemCount) pages[source] as? TrackEntry.Row else null
                        val track = paged?.takeIf { it.entryId == entryId }?.track ?: loadedRows[entryId]?.track
                        ReorderableItem(reorderableLazyListState, key = entryId) { isDragging ->
                            if (track == null) {
                                TrackRowPlaceholder()
                                return@ReorderableItem
                            }
                            val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp, label = "elevation")
                            val isPlaying = track.id == currentTrackId
                            val progress = if (isPlaying) {
                                {
                                    val durationMs = playbackState.value.durationMs
                                    if (durationMs > 0) positionMsState.value.toFloat() / durationMs else 0f
                                }
                            } else {
                                null
                            }

                            // Dragging is the only way to reorder with a finger; TalkBack gets the same two
                            // moves as actions on the row, because there is no drag gesture it can perform.
                            val reorderActions = if (dragEnabled) {
                                listOfNotNull(
                                    moveEntryAction(moveUpLabel, index, index - 1, index > 0, moveEntry),
                                    moveEntryAction(moveDownLabel, index, index + 1, index < shown.size - 1, moveEntry),
                                )
                            } else {
                                emptyList()
                            }

                            val swipeState = rememberSwipeToDismissBoxState()
                            SwipeToDismissBox(
                                state = swipeState,
                                onDismiss = { direction ->
                                    if (direction == SwipeToDismissBoxValue.StartToEnd) {
                                        playNext(track)
                                        scope.launch { swipeState.reset() }
                                    } else {
                                        removeWithUndo(listOf(entryId))
                                    }
                                },
                                backgroundContent = { SwipeActionBackground(swipeState) },
                                enableDismissFromStartToEnd = !selectionMode,
                                enableDismissFromEndToStart = !selectionMode,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .shadow(elevation)
                                        .background(MaterialTheme.colorScheme.surface)
                                        .fillMaxWidth()
                                        .semantics { if (reorderActions.isNotEmpty()) customActions = reorderActions },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (dragEnabled) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 4.dp)
                                                .size(40.dp)
                                                .draggableHandle(onDragStopped = { dropDrag() })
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
                                    } else {
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }

                                    TrackListItem(
                                        track = track,
                                        onClick = {
                                            if (selectionMode) viewModel.toggleSelected(entryId) else playFrom(index)
                                        },
                                        onLongClick = {
                                            trackActionsViewModel.longPressFeedback()
                                            viewModel.toggleSelected(entryId)
                                        },
                                        onMoreClick = {
                                            menuEntryId = entryId
                                            trackActions.openMenu(track)
                                        },
                                        isPlaying = isPlaying,
                                        isSelected = entryId in selectedEntryIds,
                                        playbackProgress = progress,
                                        resumeProgress = resumePoints.resumeFraction(track),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                if (shown != null && shown.size == 0) {
                    item(key = "empty") {
                        if (query.isNotBlank()) {
                            NoResultsState(query = query)
                        } else if (playlist != null) {
                            EmptyPlaylistState(onAddTracks = { onNavigateToAddTracks(playlistId) })
                        }
                    }
                }
            }
        }

        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .consumeWindowInsets(innerPadding)
        if (wideLayout) {
            Row(modifier = contentModifier) {
                Column(
                    modifier = Modifier
                        .weight(HEADER_PANE_WEIGHT)
                        .fillMaxHeight()
                        .onPlaced { headerPaneRight = it.positionInRoot().x + it.size.width }
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = LocalBottomOverlayPadding.current),
                ) {
                    header()
                }
                list(Modifier.weight(1f - HEADER_PANE_WEIGHT).fillMaxHeight())
            }
        } else {
            list(contentModifier)
        }
    }

    TrackScreenDialogs(trackActions)

    PlaylistMenuHost(
        menuFor = menuPlaylist,
        onDismissMenu = { menuPlaylist = null },
        onAddTracks = onNavigateToAddTracks,
        onEditRules = {},
        onDelete = onNavigateBack,
        onGoToPlaying = goToPlaying.takeIf { currentIndex >= 0 },
        shownIds = order?.ids,
    )

    if (showSortMenu) {
        SortFilterSheet(
            title = stringResource(R.string.sort_by),
            options = PlaylistTrackSort.entries.map { mode ->
                SortOption(mode, trackSortLabel(mode), trackSortIcon(mode))
            },
            selectedMode = sortOrder.sort,
            onSelect = { sort -> viewModel.setTrackOrder(PlaylistTrackOrder(sort)) },
            onDismiss = { showSortMenu = false },
            direction = sortOrder.direction.takeIf { sortOrder.sort != PlaylistTrackSort.CUSTOM },
            onDirectionChange = { direction -> viewModel.setTrackOrder(sortOrder.copy(direction = direction)) },
            footer = if (sortOrder.sort != PlaylistTrackSort.CUSTOM) {
                {
                    SortSheetAction(
                        stringResource(R.string.playlist_apply_order),
                        Lucide.drawable.lucide_ic_list_ordered,
                    ) {
                        showSortMenu = false
                        viewModel.applySortedOrder()
                    }
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun PlaylistDetailHeader(
    playlist: Playlist?,
    artworkUris: List<String>,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onAddTracks: () -> Unit,
    onCoverClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Counted with the playlist's row: the whole playlist, whatever the search narrows the list to.
    val trackCount = playlist?.trackCount ?: 0
    val totalDuration = playlist?.totalDuration ?: 0L
    CollectionHeader(
        title = playlist?.name.orEmpty(),
        subtitle = playlist?.description?.takeIf(String::isNotBlank),
        facts = listOfNotNull(
            pluralStringResource(R.plurals.tracks_count, trackCount, trackCount),
            totalDuration.takeIf { it > 0 }?.formatDuration(),
        ),
        onPlay = onPlayAll,
        onShuffle = onShuffle,
        playEnabled = trackCount > 0,
        modifier = modifier,
        artwork = {
            if (playlist != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(KitsuRadius.L))
                        .clickable(onClickLabel = stringResource(R.string.action_more), onClick = onCoverClick),
                ) {
                    PlaylistCoverArt(
                        playlist = playlist,
                        size = COLLECTION_COVER_SIZE,
                        cornerRadius = KitsuRadius.L,
                        artworkUris = artworkUris,
                    )
                }
            }
        },
        trailingAction = {
            OutlinedButton(onClick = onAddTracks) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_list_plus),
                    contentDescription = stringResource(R.string.playlist_add_tracks),
                    modifier = Modifier.size(18.dp),
                )
            }
        },
    )
}

@Composable
private fun EmptyPlaylistState(onAddTracks: () -> Unit) {
    EmptyState(
        icon = lucide(Lucide.drawable.lucide_ic_list_music),
        message = stringResource(R.string.playlist_empty),
    ) {
        EmptyStateAction(
            label = stringResource(R.string.playlist_add_tracks),
            onClick = onAddTracks,
            icon = Lucide.drawable.lucide_ic_list_plus,
        )
    }
}

@Composable
private fun trackSortLabel(mode: PlaylistTrackSort): String = stringResource(
    when (mode) {
        PlaylistTrackSort.CUSTOM -> R.string.playlist_sort_custom
        PlaylistTrackSort.TITLE -> R.string.rule_field_title
        PlaylistTrackSort.ARTIST -> R.string.rule_field_artist
        PlaylistTrackSort.ALBUM -> R.string.rule_field_album
        PlaylistTrackSort.DURATION -> R.string.rule_field_duration
        PlaylistTrackSort.ADDED -> R.string.playlist_sort_added
    },
)

@DrawableRes
private fun trackSortIcon(mode: PlaylistTrackSort): Int = when (mode) {
    PlaylistTrackSort.CUSTOM -> Lucide.drawable.lucide_ic_grip_vertical
    PlaylistTrackSort.TITLE -> Lucide.drawable.lucide_ic_arrow_down_a_z
    PlaylistTrackSort.ARTIST -> Lucide.drawable.lucide_ic_user
    PlaylistTrackSort.ALBUM -> Lucide.drawable.lucide_ic_disc_3
    PlaylistTrackSort.DURATION -> Lucide.drawable.lucide_ic_timer
    PlaylistTrackSort.ADDED -> Lucide.drawable.lucide_ic_calendar_plus
}

private const val HEADER_PANE_WEIGHT = 0.4f
private const val HEADER_ARTWORK_TILES = 4

/** One "move up"/"move down" action for a playlist row, or null where the row cannot go further. */
private fun moveEntryAction(
    label: String,
    from: Int,
    to: Int,
    enabled: Boolean,
    move: (Int, Int) -> Unit,
): CustomAccessibilityAction? = if (enabled) {
    CustomAccessibilityAction(label) {
        move(from, to)
        true
    }
} else {
    null
}
