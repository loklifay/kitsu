package dev.loklifay.kitsu.ui.screens.library.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.TrackSelection
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.navigation.ScrollToRequestedTrack
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import kotlinx.coroutines.flow.filterNotNull

/**
 * The frame shared by every "header above a list of tracks" screen; each keeps its own [header], top-bar and FAB
 * entries. In a wide window [tracksHeader] heads the track column, not the header's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
fun TrackDetailScaffold(
    title: String,
    rows: DetailRows,
    actions: TrackScreenActions,
    onNavigateBack: () -> Unit,
    onTrackClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    loading: Boolean = false,
    /** The row this screen was opened from is gone: a rescan removed it while it was on the stack. */
    notFound: Boolean = false,
    showTrackNumber: Boolean = false,
    /** Heads each disc of a multi-disc album with its number; the tracks must come sorted by disc. */
    groupByDisc: Boolean = false,
    /** Heads each run of one work with its name, where a movement then names its row. */
    groupByWork: Boolean = false,
    /** Offers a button that scrolls back to the playing track once it is off screen. */
    jumpToCurrent: Boolean = false,
    selectionSource: PlaybackSource? = null,
    /** Drawn at the end of each track row, before the duration: a play count, a badge. */
    trackTrailing: (@Composable (Track) -> Unit)? = null,
    topBarActions: @Composable RowScope.() -> Unit = {},
    /**
     * A tint from the very top of the screen (behind the status bar and the top bar) fading down
     * over the header and scrolling away with it; the top bar then turns solid.
     */
    backdrop: Color = Color.Unspecified,
    floatingActionButton: @Composable () -> Unit = {},
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
    trackActionsViewModel: TrackActionsViewModel = hiltViewModel(),
    emptyContent: LazyListScope.() -> Unit = {},
    tracksHeader: LazyListScope.() -> Unit = {},
    header: LazyListScope.() -> Unit = {},
) {
    // Neither is read here: the frame follows only which track plays, and the position and length
    // are read inside the playing row, so a play/pause or a position tick recomposes that row alone.
    val playbackState = playerViewModel.uiState.collectAsStateWithLifecycle()
    val positionMsState = playerViewModel.positionMs.collectAsStateWithLifecycle()
    val resumePoints by trackActionsViewModel.resumePoints.collectAsStateWithLifecycle()
    val currentTrackId by remember { derivedStateOf { playbackState.value.currentTrack?.id } }
    val currentTrackIndex = remember(rows, currentTrackId) { currentTrackId?.let(rows::rowOf) ?: -1 }
    ScrollToRequestedTrack(listState, currentTrackId, currentTrackIndex, rows.size)
    val heldTracks = (rows as? DetailRows.Held)?.tracks.orEmpty()
    val discStarts = remember(heldTracks, groupByDisc) { if (groupByDisc) discHeaders(heldTracks) else emptyMap() }
    val workStarts = remember(rows, groupByWork) {
        when {
            !groupByWork -> emptyMap()
            rows is DetailRows.Paged -> rows.order.headings
            else -> workHeaders(heldTracks)
        }
    }

    // Not saved with the screen: a paged list can be picked whole, past what a saved state may carry.
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    // A rescan or a hide can take picked tracks away; what is gone is simply no longer picked.
    val selection by produceState(TrackSelection.EMPTY, rows, selectedIds) {
        value = if (selectedIds.isEmpty()) {
            TrackSelection.EMPTY
        } else {
            val ids = rows.idsInOrder().filter { it in selectedIds }
            TrackSelection(ids, trackActionsViewModel.summarize(ids))
        }
    }
    val selecting = selectionSource != null && selectedIds.isNotEmpty()
    BackHandler(enabled = selecting) { selectedIds = emptySet() }

    val playLabel = stringResource(R.string.action_play)
    val selectLabel = stringResource(R.string.action_select)
    val menuLabel = stringResource(R.string.action_more)

    val wide = LocalWideLayout.current
    // Where the list starts under the transparent top bar and how tall the header was when last seen.
    // Both are state read only while drawing: a change repaints the tint and recomposes nothing.
    val backdropGeometry = remember { BackdropGeometry() }
    if (backdrop.isSpecified) {
        LaunchedEffect(listState) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }?.size }
                .filterNotNull()
                .collect { backdropGeometry.headerSize = it.toFloat() }
        }
    }
    val backdropModifier = if (backdrop.isSpecified) {
        Modifier
            .background(MaterialTheme.colorScheme.background)
            .onPlaced {
                val position = it.positionInRoot()
                backdropGeometry.screenTop = position.y.coerceAtLeast(0f)
                backdropGeometry.screenLeft = position.x
            }
            .drawBehind {
                if (wide) {
                    // The header does not scroll here: its column is tinted and reaches behind the bars and cutout.
                    val screenLeft = backdropGeometry.screenLeft
                    val paneWidth = (backdropGeometry.paneRight - screenLeft)
                        .takeIf { it > 0f } ?: (size.width * HEADER_PANE_WEIGHT)
                    val screenTop = backdropGeometry.screenTop
                    translate(left = -screenLeft, top = -screenTop) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(backdrop, backdrop.copy(alpha = backdrop.alpha * WIDE_BACKDROP_FLOOR)),
                                endY = size.height + screenTop,
                            ),
                            size = Size(screenLeft + paneWidth, size.height + screenTop),
                        )
                    }
                    return@drawBehind
                }
                // Screen top to header bottom, scrolled with the list; a typical header stands in until the real
                // one is measured, so the first frame is tinted. It reaches up behind the status bar.
                val header = backdropGeometry.headerSize.takeIf { it > 0f } ?: TYPICAL_HEADER.toPx()
                val screenTop = backdropGeometry.screenTop
                val length = screenTop + backdropGeometry.listTop + header
                val scrolled = backdropGeometry.scrolled(listState)
                if (length > 0f && scrolled < length) {
                    translate(top = -screenTop - scrolled) {
                        drawRect(
                            brush = Brush.verticalGradient(listOf(backdrop, Color.Transparent), endY = length),
                            size = Size(size.width, length),
                        )
                    }
                }
            }
    } else {
        Modifier
    }

    Scaffold(
        modifier = modifier.then(backdropModifier),
        containerColor = if (backdrop.isSpecified) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            if (selecting) {
                TrackSelectionBar(
                    selection = selection,
                    allSelected = selectedIds.size >= rows.size && rows.idsInOrder().all { it in selectedIds },
                    onSelectAll = { selectedIds = rows.idsInOrder().toSet() },
                    onClear = { selectedIds = emptySet() },
                    source = selectionSource,
                    modifier = Modifier.statusBarsPadding(),
                )
            } else {
                TopAppBar(
                    title = {
                        PaneBoundTitle(title, paneRight = if (wide) backdropGeometry.paneRight else null)
                    },
                    // The list never runs under the bar, so over a backdrop the bar stays clear for good.
                    colors = if (backdrop.isSpecified) {
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent,
                        )
                    } else {
                        TopAppBarDefaults.topAppBarColors()
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                lucide(Lucide.drawable.lucide_ic_arrow_left),
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    actions = topBarActions,
                )
            }
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (jumpToCurrent) {
                    JumpToCurrentButton(
                        listState = listState,
                        key = currentTrackId,
                        index = currentTrackIndex,
                        count = rows.size,
                        modifier = Modifier.padding(bottom = LocalBottomOverlayPadding.current),
                    )
                }
                floatingActionButton()
            }
        },
    ) { innerPadding ->
        val listTop = with(LocalDensity.current) { innerPadding.calculateTopPadding().toPx() }
        SideEffect { backdropGeometry.listTop = listTop }
        val contentModifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)
        when {
            notFound -> Box(contentModifier, contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = lucide(Lucide.drawable.lucide_ic_search_x),
                    message = stringResource(R.string.detail_not_found),
                ) {
                    EmptyStateAction(
                        label = stringResource(R.string.action_back),
                        onClick = onNavigateBack,
                        icon = Lucide.drawable.lucide_ic_arrow_left,
                    )
                }
            }

            loading -> TrackListSkeleton(contentModifier)

            else -> {
                @Composable
                fun TrackRow(index: Int, track: Track) {
                    val isPlaying = track.id == currentTrackId
                    val progress = if (isPlaying) {
                        {
                            val durationMs = playbackState.value.durationMs
                            if (durationMs > 0) positionMsState.value.toFloat() / durationMs else 0f
                        }
                    } else {
                        null
                    }
                    val toggle = { selectedIds = selectedIds.toggled(track.id) }
                    val movement = track.extended.movementLabel
                        .takeIf { groupByWork && track.extended.work != null }

                    Column {
                        discStarts[index]?.let { disc -> DiscHeader(disc) }
                        workStarts[index]?.let { work -> WorkHeader(work) }
                        TrackListItem(
                            track = track,
                            title = movement ?: track.title,
                            onClick = { if (selecting) toggle() else onTrackClick(index) },
                            onLongClick = {
                                if (selectionSource == null) {
                                    actions.openMenu(track)
                                } else {
                                    trackActionsViewModel.longPressFeedback()
                                    toggle()
                                }
                            },
                            onMoreClick = { actions.openMenu(track) },
                            isPlaying = isPlaying,
                            isSelected = track.id in selectedIds,
                            showTrackNumber = showTrackNumber,
                            playbackProgress = progress,
                            resumeProgress = resumePoints.resumeFraction(track),
                            onClickLabel = if (selecting) selectLabel else playLabel,
                            onLongClickLabel = if (selectionSource == null) menuLabel else selectLabel,
                            trailing = trackTrailing?.let { trailing -> { trailing(track) } },
                        )
                    }
                }

                val trackRows: LazyListScope.() -> Unit = {
                    tracksHeader()
                    when (rows) {
                        is DetailRows.Held -> itemsIndexed(
                            items = rows.tracks,
                            key = { _, track -> track.id },
                            contentType = { _, _ -> "track" },
                        ) { index, track -> TrackRow(index, track) }

                        is DetailRows.Paged -> items(
                            count = rows.pages.itemCount,
                            key = rows.pages.itemKey(TrackEntry::key),
                            contentType = rows.pages.itemContentType { "track" },
                        ) { index ->
                            when (val entry = rows.pages[index]) {
                                is TrackEntry.Row -> TrackRow(entry.row, entry.track)
                                is TrackEntry.Header, is TrackEntry.Gone -> Unit
                                null -> TrackRowPlaceholder()
                            }
                        }
                    }

                    if (rows.size == 0) emptyContent()
                }
                val bottomPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current)

                if (wide) {
                    // The header gets its own column beside the tracks, so it does not fill a short window.
                    Row(modifier = contentModifier) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(HEADER_PANE_WEIGHT)
                                .fillMaxHeight()
                                .onPlaced {
                                    backdropGeometry.paneRight = it.positionInRoot().x + it.size.width
                                },
                            contentPadding = bottomPadding,
                            content = header,
                        )
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f - HEADER_PANE_WEIGHT).fillMaxHeight(),
                            contentPadding = bottomPadding,
                            content = trackRows,
                        )
                    }
                } else {
                    LazyColumn(state = listState, modifier = contentModifier, contentPadding = bottomPadding) {
                        header()
                        trackRows()
                    }
                }
            }
        }
    }

    TrackScreenDialogs(actions)
}

/**
 * A top bar title that ends where a wide layout's header pane does.
 * [paneRight] is in root coordinates; null lets the title take the whole bar.
 */
@Composable
internal fun PaneBoundTitle(title: String, paneRight: Float?) {
    var left by remember { mutableFloatStateOf(0f) }
    val maxWidth = paneRight?.let { right ->
        with(LocalDensity.current) { (right - left).toDp() - TITLE_PANE_GAP }
    }
    Text(
        text = title,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .onPlaced { left = it.positionInRoot().x }
            .then(if (maxWidth != null && maxWidth > 0.dp) Modifier.widthIn(max = maxWidth) else Modifier),
    )
}

/** Grey rows where the tracks will be, so the screen keeps its shape while the subject loads. */
@Composable
private fun TrackListSkeleton(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        repeat(SKELETON_ROWS) { TrackRowPlaceholder() }
    }
}

internal fun Set<Long>.toggled(id: Long): Set<Long> = if (id in this) this - id else this + id

/**
 * What a detail screen lists: tracks held whole, or an order paged in for a folder, genre or artist that may run to
 * tens of thousands.
 */
sealed interface DetailRows {
    val size: Int

    fun rowOf(trackId: Long): Int

    fun idsInOrder(): List<Long>

    class Held(val tracks: List<Track>) : DetailRows {
        override val size: Int get() = tracks.size

        override fun rowOf(trackId: Long): Int = tracks.indexOfFirst { it.id == trackId }

        override fun idsInOrder(): List<Long> = tracks.map(Track::id)
    }

    class Paged(val order: TrackOrder, val pages: LazyPagingItems<TrackEntry>) : DetailRows {
        override val size: Int get() = order.size

        override fun rowOf(trackId: Long): Int = order.rowOf(trackId)

        override fun idsInOrder(): List<Long> = order.ids.asList()
    }
}

/** Nothing until the order is read; the screen shows its skeleton meanwhile. */
@Composable
fun rememberDetailRows(order: TrackOrder?, pages: LazyPagingItems<TrackEntry>): DetailRows =
    remember(order, pages) { order?.let { DetailRows.Paged(it, pages) } ?: DetailRows.Held(emptyList()) }

private const val SKELETON_ROWS = 8
private const val HEADER_PANE_WEIGHT = 0.4f
private const val WIDE_BACKDROP_FLOOR = 0.35f

/**
 * How far the list has moved its header up, in pixels. Past the header each row counts as tall as the first
 * visible one, so the tint keeps sliding.
 */
@Stable
private class BackdropGeometry {
    var screenTop by mutableFloatStateOf(0f)
    var listTop by mutableFloatStateOf(0f)
    var headerSize by mutableFloatStateOf(0f)
    var screenLeft by mutableFloatStateOf(0f)
    var paneRight by mutableFloatStateOf(0f)

    fun scrolled(state: LazyListState): Float {
        val index = state.firstVisibleItemIndex
        val offset = state.firstVisibleItemScrollOffset.toFloat()
        if (index == 0) return offset
        val rowSize = state.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.toFloat() ?: 0f
        return headerSize + (index - 1) * rowSize + offset
    }
}

private val TITLE_PANE_GAP = 16.dp

/** Stands in for the header's height on the frames before it is measured. */
private val TYPICAL_HEADER = 200.dp
