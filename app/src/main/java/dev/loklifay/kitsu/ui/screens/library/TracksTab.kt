package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.OrderEntry
import dev.loklifay.kitsu.domain.model.ScanProgress
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackGrouping
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.TrackRun
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.LocalPlayingTrackAccent
import dev.loklifay.kitsu.ui.LocalTrackCoverSize
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberFileFacts
import dev.loklifay.kitsu.ui.components.common.rememberNotificationPermission
import dev.loklifay.kitsu.ui.components.common.rememberPermissionRequest
import dev.loklifay.kitsu.ui.navigation.OnTabReselected
import dev.loklifay.kitsu.ui.navigation.ScrollToRequestedTrack
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.screens.library.components.ALPHABET_RAIL_WIDTH
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetIndex
import dev.loklifay.kitsu.ui.screens.library.components.SelectionCheck
import dev.loklifay.kitsu.ui.screens.library.components.TrackListItem
import dev.loklifay.kitsu.ui.screens.library.components.TrackRowPlaceholder
import dev.loklifay.kitsu.ui.screens.library.components.resumeFraction
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.tileColumns
import dev.loklifay.kitsu.util.FileFacts
import dev.loklifay.kitsu.util.audioFormatName
import dev.loklifay.kitsu.util.mediaReadPermission
import kotlinx.coroutines.delay

/** What the all-tracks tab shows and how; the rows arrive a page at a time, filtered and sorted. */
class TracksTabContent(
    /** Null until the first order is read, so a library still loading does not look empty. */
    val order: TrackOrder?,
    val pages: LazyPagingItems<TrackEntry>,
    val grouping: TrackGrouping?,
    val selectedTrackIds: Set<Long>,
    /** Where each unfinished track was left, keyed by track id; see `resumeFraction`. */
    val resumePoints: Map<Long, Long>,
    /** The list is already narrowed by a query, so an empty one means no match, not no library. */
    val searchActive: Boolean,
)

class TracksTabLook(
    val listViewMode: String,
    val gridColumns: Int,
    val showTrackNumbers: Boolean,
    val showDuration: Boolean,
    val alphabetBarMode: AlphabetBarMode,
)

class TracksTabCallbacks(
    /** [row] is the track's place in the order, which "play from here" starts at. */
    val onTrackClick: (row: Int, track: Track) -> Unit,
    val onTrackLongClick: (Track) -> Unit,
    val onTrackMoreClick: (Track) -> Unit,
    val onPlayGroup: (TrackRun) -> Unit,
    val onScanLibrary: () -> Unit,
    val onCancelScan: () -> Unit,
    val onSearchEverywhere: () -> Unit,
    val onAtTopChange: (Boolean) -> Unit,
    val onLetterChange: () -> Unit = {},
)

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
fun TracksTab(
    content: TracksTabContent,
    look: TracksTabLook,
    callbacks: TracksTabCallbacks,
    currentPlayingTrackId: Long?,
    /** The playing track's position as a fraction, read only by its row while drawing. */
    playbackProgress: () -> Float,
    isScanning: Boolean,
    scanProgress: () -> ScanProgress,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
    /** Separate from [topPadding] so the rail follows the floating header without moving the list. */
    railTopPadding: Dp = topPadding,
    scanProgressTopPadding: Dp = 8.dp,
) {
    val order = content.order
    val pages = content.pages
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val bottomOverlayPadding = LocalBottomOverlayPadding.current
    val isGrid = look.listViewMode == "grid"
    OnTabReselected("library") {
        if (isGrid) gridState.animateScrollToItem(0) else listState.animateScrollToItem(0)
    }

    LaunchedEffect(isGrid, listState, gridState) {
        snapshotFlow {
            if (isGrid) {
                gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
            } else {
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            }
        }.collect { atTop -> callbacks.onAtTopChange(atTop) }
    }

    var highlightTrackId by remember { mutableStateOf<Long?>(null) }
    val currentTrackRow = remember(order, currentPlayingTrackId) {
        currentPlayingTrackId?.let { order?.rowOf(it) } ?: -1
    }
    ScrollToRequestedTrack(
        trackId = currentPlayingTrackId,
        trackIndex = currentTrackRow,
        trackCount = order?.entryCount ?: 0,
        totalItems = {
            if (isGrid) gridState.layoutInfo.totalItemsCount else listState.layoutInfo.totalItemsCount
        },
        scrollTo = { index ->
            if (isGrid) gridState.animateScrollToItem(index) else listState.animateScrollToItem(index)
        },
        lazyIndexOf = { order?.positionOfRow(currentTrackRow) ?: currentTrackRow },
        onScroll = { highlightTrackId = currentPlayingTrackId },
    )
    LaunchedEffect(highlightTrackId) {
        if (highlightTrackId == null) return@LaunchedEffect
        delay(HIGHLIGHT_DURATION_MS)
        highlightTrackId = null
    }

    // A scan reports its progress in a notification, so notifications are asked for first.
    val withNotifications = rememberNotificationPermission()
    val readRequest = rememberPermissionRequest(
        permission = mediaReadPermission,
        rationale = R.string.permission_required_message,
        icon = Lucide.drawable.lucide_ic_music,
        onResult = { granted -> if (granted) withNotifications(callbacks.onScanLibrary) },
    )
    val scanWithPermission: () -> Unit = readRequest::request

    val rowParams = RowParams(
        content = content,
        look = look,
        callbacks = callbacks,
        currentPlayingTrackId = currentPlayingTrackId,
        highlightTrackId = highlightTrackId,
        playbackProgress = playbackProgress,
    )

    PullToRefreshBox(
        isRefreshing = false, // the scan card below shows the progress
        onRefresh = scanWithPermission,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                order == null -> Unit

                order.entryCount == 0 && content.searchActive -> NoResultsState(Modifier.padding(top = topPadding)) {
                    EmptyStateAction(
                        label = stringResource(R.string.library_search_everywhere),
                        onClick = callbacks.onSearchEverywhere,
                        icon = Lucide.drawable.lucide_ic_text_search,
                        primary = false,
                    )
                }

                order.entryCount == 0 -> EmptyState(
                    icon = lucide(Lucide.drawable.lucide_ic_music),
                    message = stringResource(R.string.empty_tracks),
                    modifier = Modifier.padding(top = topPadding),
                ) {
                    EmptyStateAction(
                        label = stringResource(R.string.action_scan),
                        onClick = scanWithPermission,
                        icon = Lucide.drawable.lucide_ic_refresh_cw,
                    )
                }

                isGrid -> {
                    val railLetters = order.letters?.takeIf { content.grouping == null && it.available.isNotEmpty() }
                    LazyVerticalGrid(
                        columns = if (look.gridColumns > 0) {
                            tileColumns(look.gridColumns)
                        } else {
                            GridCells.Adaptive(minSize = 120.dp)
                        },
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(
                            start = 8.dp,
                            end = if (railLetters != null) ALPHABET_RAIL_WIDTH else 8.dp,
                            top = topPadding + 8.dp,
                            bottom = 8.dp + bottomOverlayPadding,
                        ),
                    ) {
                        items(
                            count = pages.itemCount,
                            key = pages.itemKey(TrackEntry::key),
                            contentType = pages.itemContentType(::gridContentType),
                            span = { index ->
                                val header = index < order.entryCount && order.entryAt(index) is OrderEntry.Header
                                GridItemSpan(if (header) maxLineSpan else 1)
                            },
                        ) { index ->
                            when (val entry = pages[index]) {
                                is TrackEntry.Header -> GroupHeader(entry.run, content.grouping) {
                                    callbacks.onPlayGroup(entry.run)
                                }

                                is TrackEntry.Row -> TrackGridCard(entry.row, entry.track, rowParams)

                                is TrackEntry.Gone -> Unit

                                null -> GridCardPlaceholder()
                            }
                        }
                    }
                    AlphabetIndex(
                        letters = railLetters,
                        gridState = gridState,
                        mode = look.alphabetBarMode,
                        onLetterChange = callbacks.onLetterChange,
                        topPadding = railTopPadding,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }

                else -> {
                    val detailed = look.listViewMode == "detailed"
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = topPadding, bottom = bottomOverlayPadding),
                    ) {
                        items(
                            count = pages.itemCount,
                            key = pages.itemKey(TrackEntry::key),
                            contentType = pages.itemContentType { entry -> listContentType(entry, detailed) },
                        ) { index ->
                            when (val entry = pages[index]) {
                                is TrackEntry.Header -> GroupHeader(entry.run, content.grouping) {
                                    callbacks.onPlayGroup(entry.run)
                                }

                                is TrackEntry.Row -> TrackRow(entry.row, entry.track, detailed, rowParams)

                                is TrackEntry.Gone -> Unit

                                null -> TrackRowPlaceholder()
                            }
                        }
                    }
                    AlphabetIndex(
                        letters = order.letters.takeIf { content.grouping == null },
                        listState = listState,
                        mode = look.alphabetBarMode,
                        onLetterChange = callbacks.onLetterChange,
                        topPadding = railTopPadding,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }

            val motion = currentMotion()
            AnimatedVisibility(
                visible = isScanning,
                enter = motion.enter(fadeIn()),
                exit = motion.exit(fadeOut()),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = scanProgressTopPadding)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                ScanCard(progress = scanProgress, onStop = callbacks.onCancelScan)
            }
        }
    }
}

/** What a track row needs from the tab, bundled so the list and the grid builders stay short. */
private class RowParams(
    val content: TracksTabContent,
    val look: TracksTabLook,
    val callbacks: TracksTabCallbacks,
    val currentPlayingTrackId: Long?,
    val highlightTrackId: Long?,
    val playbackProgress: () -> Float,
)

private fun listContentType(entry: TrackEntry, detailed: Boolean): String = when (entry) {
    is TrackEntry.Header -> "group"
    is TrackEntry.Row -> if (detailed) "track_detailed" else "track"
    is TrackEntry.Gone -> "gone"
}

private fun gridContentType(entry: TrackEntry): String = when (entry) {
    is TrackEntry.Header -> "group"
    is TrackEntry.Row -> "track_grid"
    is TrackEntry.Gone -> "gone"
}

@Composable
private fun TrackRow(row: Int, track: Track, detailed: Boolean, params: RowParams) {
    val isPlaying = track.id == params.currentPlayingTrackId
    val selecting = params.content.selectedTrackIds.isNotEmpty()
    Column {
        TrackListItem(
            track = track,
            onClick = { params.callbacks.onTrackClick(row, track) },
            onLongClick = { params.callbacks.onTrackLongClick(track) },
            onMoreClick = { params.callbacks.onTrackMoreClick(track) },
            isPlaying = isPlaying,
            isSelected = track.id in params.content.selectedTrackIds,
            showTrackNumber = params.look.showTrackNumbers,
            showDuration = params.look.showDuration,
            playbackProgress = params.playbackProgress.takeIf { isPlaying },
            resumeProgress = params.content.resumePoints.resumeFraction(track),
            isHighlighted = track.id == params.highlightTrackId,
            onClickLabel = stringResource(if (selecting) R.string.action_select else R.string.action_play),
            onLongClickLabel = stringResource(R.string.action_select),
        )
        if (detailed) TrackFacts(track, rememberFileFacts())
    }
}

/** A card whose page has not loaded yet, as tall as one that has. */
@Composable
private fun GridCardPlaceholder() {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.M),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
            Spacer(Modifier.height(GRID_CAPTION_HEIGHT))
        }
    }
}

/** Format, bitrate, sample rate and size under the row, lined up with its title. */
@Composable
private fun TrackFacts(track: Track, fileFacts: FileFacts) {
    val facts = listOfNotNull(
        audioFormatName(track.fileName, track.mimeType),
        track.bitrate?.let(fileFacts::bitrate),
        track.sampleRate?.let(fileFacts::sampleRate),
        fileFacts.fileSize(track.fileSize),
    )
    // One quiet line: pills would make every row of a long list taller.
    Text(
        text = facts.joinToString(" • "),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = FACTS_ALPHA),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = ROW_PADDING + LocalTrackCoverSize.current + COVER_GAP, bottom = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackGridCard(row: Int, track: Track, params: RowParams) {
    val isPlaying = track.id == params.currentPlayingTrackId
    val selected = track.id in params.content.selectedTrackIds
    val playingTint = if (isPlaying) LocalPlayingTrackAccent.current else null
    val highlight by animateColorAsState(
        targetValue = if (track.id == params.highlightTrackId) {
            MaterialTheme.colorScheme.primary.copy(alpha = HIGHLIGHT_ALPHA)
        } else {
            Color.Transparent
        },
        animationSpec = currentMotion().spec(tween(durationMillis = HIGHLIGHT_FADE_MS)),
        label = "grid_highlight",
    )
    val shape = RoundedCornerShape(KitsuRadius.M)
    val container = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer

        playingTint != null -> playingTint.copy(alpha = PLAYING_CARD_TINT_ALPHA)
            .compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)

        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val selecting = params.content.selectedTrackIds.isNotEmpty()
    // Clipped before the click, so the ripple keeps to the card's corners.
    Surface(
        shape = shape,
        color = container,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(highlight)
            .then(if (playingTint != null) Modifier.border(2.dp, playingTint, shape) else Modifier)
            .combinedClickable(
                onClickLabel = stringResource(if (selecting) R.string.action_select else R.string.action_play),
                onLongClickLabel = stringResource(R.string.action_select),
                onClick = { params.callbacks.onTrackClick(row, track) },
                onLongClick = { params.callbacks.onTrackLongClick(track) },
            ),
    ) {
        Column {
            Box(
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                contentAlignment = Alignment.Center,
            ) {
                if (track.artworkUri != null) {
                    AsyncImage(
                        model = track.artworkUri,
                        contentDescription = track.album,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_music),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = PLACEHOLDER_ALPHA),
                        modifier = Modifier.size(32.dp),
                    )
                }
                SelectionCheck(selected = selected, checkSize = 40.dp)
            }
            if (isPlaying) {
                LinearProgressIndicator(
                    progress = params.playbackProgress,
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = playingTint ?: MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent,
                    drawStopIndicator = {},
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp, top = 8.dp, bottom = 8.dp)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = playingTint ?: MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (playingTint != null) FontWeight.Bold else null,
                    )
                    Text(
                        text = artistLabel(track.artist),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { params.callbacks.onTrackMoreClick(track) }) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                        contentDescription = stringResource(R.string.action_more),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** A run's name and size, and a way to play just that run. */
@Composable
private fun GroupHeader(run: TrackRun, grouping: TrackGrouping?, onPlay: () -> Unit) {
    val name = when {
        grouping == TrackGrouping.ARTIST -> artistLabel(run.label)
        run.label.isNotBlank() -> run.label
        grouping == TrackGrouping.ALBUM -> stringResource(R.string.group_no_album)
        grouping == TrackGrouping.YEAR -> stringResource(R.string.group_no_year)
        grouping == TrackGrouping.COMPOSER -> stringResource(R.string.group_no_composer)
        else -> stringResource(R.string.group_no_genre)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.tracks_count, run.size, run.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onPlay) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_play),
                contentDescription = stringResource(R.string.library_play_group, name),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The running scan: what it is doing, how far it got, and the way to stop it. */
@Composable
private fun ScanCard(progress: () -> ScanProgress, onStop: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(SCAN_CARD_HEIGHT / 2),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().height(SCAN_CARD_HEIGHT),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
            Spacer(Modifier.width(12.dp))
            val current = progress()
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = when (current) {
                        is ScanProgress.Scanning -> if (current.totalEstimate > 0) {
                            stringResource(R.string.scan_card_progress, current.scannedCount, current.totalEstimate)
                        } else {
                            stringResource(R.string.library_scanning)
                        }

                        else -> stringResource(R.string.scan_preparing)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
                if (current is ScanProgress.Scanning && current.totalEstimate > 0) {
                    LinearProgressIndicator(
                        progress = { current.progressFraction },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }
            IconButton(onClick = onStop) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_x),
                    contentDescription = stringResource(R.string.scan_stop),
                )
            }
        }
    }
}

private const val HIGHLIGHT_DURATION_MS = 800L
private const val HIGHLIGHT_FADE_MS = 600
private const val HIGHLIGHT_ALPHA = 0.15f
private const val PLACEHOLDER_ALPHA = 0.5f
private const val FACTS_ALPHA = 0.7f

/** How strongly the playing track's card takes its accent, matching the list row. */
private const val PLAYING_CARD_TINT_ALPHA = 0.12f

/** A row's side padding and the gap after its cover, as `TrackListItem` lays them out. */
private val ROW_PADDING = 16.dp
private val COVER_GAP = 12.dp

/** A grid card's title, artist and "more" button under the cover. */
private val GRID_CAPTION_HEIGHT = 48.dp

/** Clear of the alphabet rail. */
private val SCAN_CARD_HEIGHT = 52.dp
