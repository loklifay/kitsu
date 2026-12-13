package dev.loklifay.kitsu.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.isRunning
import dev.loklifay.kitsu.ui.components.common.CountPill
import dev.loklifay.kitsu.ui.components.common.FieldButton
import dev.loklifay.kitsu.ui.components.common.FloatingSearchField
import dev.loklifay.kitsu.ui.components.common.rememberHideOnScroll
import dev.loklifay.kitsu.ui.components.common.rememberQueryState
import dev.loklifay.kitsu.ui.navigation.SearchQueryRequest
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.TrackScreenDialogs
import dev.loklifay.kitsu.ui.screens.library.components.TrackSelectionBar
import dev.loklifay.kitsu.ui.screens.library.components.rememberTrackScreenActions
import dev.loklifay.kitsu.ui.screens.tageditor.BatchTagEditorSheet
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.LibraryViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import dev.loklifay.kitsu.ui.viewmodels.rememberNoTracksToast
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel

@Composable
@Suppress("LongMethod")
fun LibraryScreen(
    navigation: TrackNavigation = TrackNavigation.NONE,
    onOpenSearch: () -> Unit = {},
    currentPlayingTrackId: Long? = null,
    viewModel: LibraryViewModel = hiltViewModel(),
    trackActionsViewModel: TrackActionsViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
) {
    val appearancePrefs by settingsViewModel.appearancePreferences.collectAsStateWithLifecycle()
    // A scan publishes a new progress per track; only the card reads it, the screen follows the flag.
    val scanProgress = viewModel.scanProgress.collectAsStateWithLifecycle()
    val isScanning by remember {
        derivedStateOf { scanProgress.value.isRunning }
    }

    val order by viewModel.trackOrder.collectAsStateWithLifecycle()
    val pages = viewModel.trackPages.collectAsLazyPagingItems()
    val grouping by viewModel.grouping.collectAsStateWithLifecycle()
    val trackCount by viewModel.trackCount.collectAsStateWithLifecycle()
    val trackSort by viewModel.trackSort.collectAsStateWithLifecycle()
    val selectedTrackIds by viewModel.selectedTrackIds.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    // A grouped list plays in the order it is drawn, which is the order's own.
    val playFrom: (Int) -> Unit = { row ->
        val source = PlaybackSource.libraryFiltered(viewModel.filterQuery.value)
        order?.let { playerViewModel.playOrder(it.ids, row, source) }
    }

    // Only which track plays matters here; a play/pause or queue change must not rebuild the tab.
    val playbackState = playerViewModel.uiState.collectAsStateWithLifecycle()
    val positionMs = playerViewModel.positionMs.collectAsStateWithLifecycle()
    val playingTrackId by remember { derivedStateOf { playbackState.value.currentTrack?.id } }
    val activeTrackId = currentPlayingTrackId ?: playingTrackId
    val playbackProgress = remember {
        {
            val durationMs = playbackState.value.durationMs
            if (durationMs > 0) positionMs.value.toFloat() / durationMs else 0f
        }
    }

    val resumePoints by trackActionsViewModel.resumePoints.collectAsStateWithLifecycle()
    var batchTagTracks by remember { mutableStateOf(emptyList<Track>()) }
    var showSortSheet by remember { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }
    val searchQuery = rememberQueryState(viewModel.filterQuery.value, viewModel::setFilterQuery)
    val queryRequest by SearchQueryRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(queryRequest) {
        val request = queryRequest?.takeIf { it.target == SearchQueryRequest.Target.LIBRARY } ?: return@LaunchedEffect
        searchQuery.setTextAndPlaceCursorAtEnd(request.query)
        SearchQueryRequest.consume()
    }
    // The later handler wins: back clears a selection first, then the query.
    BackHandler(enabled = searchQuery.text.isNotEmpty(), onBack = searchQuery::clearText)
    BackHandler(enabled = selectedTrackIds.isNotEmpty(), onBack = viewModel::clearSelection)

    val header = rememberHideOnScroll()
    val trackActions = rememberTrackScreenActions(
        onPlayNow = { track -> order?.rowOf(track.id)?.takeIf { it >= 0 }?.let(playFrom) },
        navigation = navigation,
    )

    // Follows the floating search row: with it gone the rail reaches the top and the scan card moves up.
    val animatedHeaderPadding by animateDpAsState(
        targetValue = if (header.visible) SEARCH_ROW_HEIGHT else COLLAPSED_TOP_PADDING,
        animationSpec = currentMotion().spec(spring(stiffness = Spring.StiffnessMedium)),
        label = "header_top_padding",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(header.connection),
    ) {
        TracksTab(
            content = TracksTabContent(
                order = order,
                pages = pages,
                grouping = grouping,
                selectedTrackIds = selectedTrackIds,
                resumePoints = resumePoints,
                searchActive = searchQuery.text.isNotBlank(),
            ),
            look = TracksTabLook(
                listViewMode = appearancePrefs.listViewMode,
                gridColumns = appearancePrefs.gridColumns,
                showTrackNumbers = appearancePrefs.showTrackNumbers,
                showDuration = appearancePrefs.showDuration,
                alphabetBarMode = AlphabetBarMode.fromKey(appearancePrefs.alphabetBarMode),
            ),
            callbacks = TracksTabCallbacks(
                onTrackClick = { row, track ->
                    if (selectedTrackIds.isNotEmpty()) viewModel.toggleSelected(track.id) else playFrom(row)
                },
                onTrackLongClick = {
                    trackActionsViewModel.longPressFeedback()
                    viewModel.toggleSelected(it.id)
                },
                onTrackMoreClick = trackActions::openMenu,
                onPlayGroup = { run ->
                    order?.let {
                        playerViewModel.playOrder(
                            it.idsOf(run),
                            0,
                            PlaybackSource.libraryFiltered(viewModel.filterQuery.value),
                        )
                    }
                },
                onScanLibrary = viewModel::scanLibrary,
                onLetterChange = trackActionsViewModel::selectionFeedback,
                onCancelScan = viewModel::cancelScan,
                onSearchEverywhere = onOpenSearch,
                onAtTopChange = { header.atTop = it },
            ),
            currentPlayingTrackId = activeTrackId,
            playbackProgress = playbackProgress,
            isScanning = isScanning,
            scanProgress = { scanProgress.value },
            topPadding = SEARCH_ROW_HEIGHT,
            railTopPadding = animatedHeaderPadding,
            scanProgressTopPadding = animatedHeaderPadding,
        )

        Column(modifier = Modifier.align(Alignment.TopCenter)) {
            // One slot for both: the bar and the search field replace each other.
            Box {
                val allSelected = remember(order, selectedTrackIds) {
                    order?.let { shown -> shown.size > 0 && shown.ids.all { it in selectedTrackIds } } == true
                }
                val noTracks = rememberNoTracksToast()
                TrackSelectionBar(
                    selection = selection,
                    allSelected = allSelected,
                    onSelectAll = viewModel::selectAllShown,
                    onClear = viewModel::clearSelection,
                    source = PlaybackSource.Library,
                    onEditTags = { trackActionsViewModel.withTracks(selection.ids, noTracks) { batchTagTracks = it } },
                )

                SearchSlot(visible = header.visible && selectedTrackIds.isEmpty()) {
                    FloatingSearchField(
                        state = searchQuery,
                        placeholder = stringResource(R.string.library_search_placeholder),
                        onFocusChange = { isSearchFocused = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        // The field filters the open tab; this opens the search over the whole library.
                        FieldButton(
                            icon = Lucide.drawable.lucide_ic_text_search,
                            contentDescription = stringResource(R.string.search_open_global),
                            onClick = onOpenSearch,
                        )
                        FieldButton(
                            icon = grouping?.let(::groupingIcon) ?: sortIcon(trackSort.mode),
                            contentDescription = stringResource(R.string.action_sort),
                            active = showSortSheet,
                            onClick = { showSortSheet = true },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                val motion = currentMotion()
                AnimatedVisibility(
                    visible = isSearchFocused && header.visible && !showSortSheet,
                    enter = motion.enter(
                        slideInVertically(
                            initialOffsetY = { -it },
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        ) + fadeIn(),
                    ),
                    exit = motion.exit(
                        slideOutVertically(
                            targetOffsetY = { -it },
                            animationSpec = spring(stiffness = Spring.StiffnessHigh),
                        ) + fadeOut(),
                    ),
                ) {
                    val count = if (searchQuery.text.isBlank()) trackCount else order?.size ?: 0
                    CountPill(
                        text = pluralStringResource(R.plurals.tracks_count, count, count),
                        modifier = Modifier.padding(end = 20.dp, top = 2.dp),
                    )
                }
            }
        }
    }

    if (showSortSheet) {
        LibrarySortSheet(
            sort = trackSort,
            options = trackSortOptions(),
            onSort = viewModel::setTrackSort,
            onDismiss = { showSortSheet = false },
            extraContent = { GroupingChips(selected = grouping, onSelect = viewModel::setGrouping) },
        )
    }

    TrackScreenDialogs(trackActions)

    if (batchTagTracks.isNotEmpty()) {
        BatchTagEditorSheet(
            tracks = batchTagTracks,
            onDismiss = { batchTagTracks = emptyList() },
            onDone = viewModel::clearSelection,
        )
    }
}

/** Height the floating search row occupies, and so the inset the list keeps under it. */
private val SEARCH_ROW_HEIGHT = 68.dp

/** What is left above the rail once the search row has slid away. */
private val COLLAPSED_TOP_PADDING = 8.dp

/** Unscoped on purpose: it shares a Box inside a Column with the selection bar. */
@Composable
private fun SearchSlot(visible: Boolean, content: @Composable () -> Unit) {
    val motion = currentMotion()
    AnimatedVisibility(
        visible = visible,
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
        content()
    }
}
