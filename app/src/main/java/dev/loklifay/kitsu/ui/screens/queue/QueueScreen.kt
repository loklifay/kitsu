package dev.loklifay.kitsu.ui.screens.queue

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.dao.QueueSummary
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.RepeatMode
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.MediaItemMapper.toTrack
import dev.loklifay.kitsu.service.QueueEntry
import dev.loklifay.kitsu.service.lineTitle
import dev.loklifay.kitsu.service.sourceGeneration
import dev.loklifay.kitsu.service.sourcePosition
import dev.loklifay.kitsu.ui.LocalTrackCoverSize
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.AppBarTitle
import dev.loklifay.kitsu.ui.components.common.ControlButton
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.QuickAction
import dev.loklifay.kitsu.ui.components.common.SectionLabel
import dev.loklifay.kitsu.ui.components.common.SwipeActionBackground
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.listeningTimeLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.currentRowAccent
import dev.loklifay.kitsu.ui.screens.library.components.TrackContextMenu
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.rememberTrackActionHandler
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistPickerSheet
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlaylistViewModel
import dev.loklifay.kitsu.ui.viewmodels.QueuesViewModel
import dev.loklifay.kitsu.ui.viewmodels.rememberNoTracksToast
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import dev.loklifay.kitsu.util.formatDuration
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

private const val CURRENT_TRACK_ANCHOR = 0.33f
private val SHUFFLE_ICON_SIZE = 40.dp

class QueueTrackCallbacks(
    val onShowFileInfo: (Track) -> Unit,
    val onAddToPlaylist: (Track) -> Unit,
    val navigation: TrackNavigation?,
)

internal fun playedTimelineIndices(entries: List<QueueEntry>, currentRow: Int): List<Int> =
    entries.take(currentRow.coerceIn(0, entries.size)).map { it.timelineIndex }

internal fun unavailableTimelineIndices(
    entries: List<QueueEntry>,
    currentRow: Int,
    unavailableTrackIds: Set<Long>,
): List<Int> = entries
    .filterIndexed { row, entry -> row != currentRow && entry.mediaItem.mediaId.toLongOrNull() in unavailableTrackIds }
    .map { it.timelineIndex }

/** Null if [fromRow] is already right after the playing row, or is the playing row. */
internal fun playNextTarget(fromRow: Int, currentRow: Int): Int? = when {
    fromRow == currentRow || fromRow == currentRow + 1 -> null
    fromRow > currentRow -> currentRow + 1
    else -> currentRow
}

/**
 * [entry] of the [old] queue in the [new] one. The same track may be queued several times, so in a changed queue
 * only a unique entry is followed; null when it is gone or ambiguous.
 */
internal fun followEntry(entry: QueueEntry, old: List<QueueEntry>, new: List<QueueEntry>): QueueEntry? {
    val occurrences = new.associate { it.timelineIndex to it.occurrence() }
    if (occurrences == old.associate { it.timelineIndex to it.occurrence() }) {
        return new.firstOrNull { it.timelineIndex == entry.timelineIndex }
    }
    val occurrence = entry.occurrence()
    if (old.count { it.occurrence() == occurrence } != 1) return null
    return new.singleOrNull { it.occurrence() == occurrence }
}

private fun QueueEntry.occurrence() =
    Triple(mediaItem.mediaId, mediaItem.sourceGeneration(), mediaItem.sourcePosition())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
    modifier: Modifier = Modifier,
    headerModifier: Modifier = Modifier,
    onNavigateBack: () -> Unit = {},
    trackCallbacks: QueueTrackCallbacks? = null,
    /** Null leaves a long list's notes as plain text. */
    onOpenSource: ((PlaybackSource) -> Unit)? = null,
    classicalTitles: Boolean = false,
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    queuesViewModel: QueuesViewModel = hiltViewModel(),
) {
    val playbackState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val artworkColors by playerViewModel.artworkColors.collectAsStateWithLifecycle()
    val unavailableTrackIds by playerViewModel.unavailableTrackIds.collectAsStateWithLifecycle()
    val historyCollapsed by queuesViewModel.historyCollapsed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // Local copy so a drag reorders live; re-synced on timeline version and shuffle, not on the playing track.
    val rows = remember { QueueRows() }
    var menuEntry by remember { mutableStateOf<QueueEntry?>(null) }
    LaunchedEffect(playbackState.queueVersion, playbackState.queueSize, playbackState.shuffleEnabled) {
        val entries = playerViewModel.getQueueEntries()
        menuEntry = menuEntry?.let { followEntry(it, rows.entries, entries) }
        rows.replaceWith(entries)
    }
    val currentIndex by remember {
        derivedStateOf { rows.positionOf(playbackState.currentIndex).coerceAtLeast(0) }
    }
    val upNextDuration by remember {
        derivedStateOf {
            rows.entries.drop(currentIndex + 1).sumOf { it.mediaItem.mediaMetadata.durationMs ?: 0L }
        }
    }

    val removedMessage = stringResource(R.string.queue_removed)
    val clearedMessage = stringResource(R.string.queue_cleared)
    val undoLabel = stringResource(R.string.action_undo)

    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var playlistName by rememberSaveable { mutableStateOf("") }
    var showQueueActions by remember { mutableStateOf(false) }
    var editingQueue by remember { mutableStateOf<QueueSummary?>(null) }
    val multipleQueues by queuesViewModel.multipleQueues.collectAsStateWithLifecycle()
    val queues by queuesViewModel.summaries.collectAsStateWithLifecycle()
    val activeQueueId by queuesViewModel.activeQueueId.collectAsStateWithLifecycle()
    val lastQueueMessage = stringResource(R.string.queue_delete_last)
    // One snapshot for the picker's count, its ticks and the write.
    var pickedIds by remember { mutableStateOf<List<Long>?>(null) }
    val userPlaylists by playlistViewModel.userPlaylists.collectAsStateWithLifecycle()
    val noTracks = rememberNoTracksToast()
    val saveFailedMessage = stringResource(R.string.queue_save_failed)
    val saveQueue: (String, List<Long>?) -> Unit = { name, trackIds ->
        playerViewModel.saveQueueAsPlaylist(
            name = name,
            trackIds = trackIds,
            onSuccess = {
                ToastManager.show(resources.getString(R.string.queue_save_success, name), ToastType.SUCCESS)
            },
            onError = { ToastManager.show(saveFailedMessage, ToastType.ERROR) },
        )
    }

    val removeWithUndo: (Collection<Int>, String) -> Unit = { indices, message ->
        playerViewModel.removeQueueEntries(indices)?.let { removal ->
            ToastManager.undoable(message, undoLabel) { playerViewModel.restoreQueueEntries(removal) }
        }
    }
    val playNext: (QueueEntry) -> Unit = { entry ->
        val from = rows.positionOf(entry.timelineIndex)
        playNextTarget(from, currentIndex)?.let { to -> playerViewModel.moveInQueue(from, to) }
    }

    val deleteQueue: (QueueSummary) -> Unit = { queue ->
        val label = queueLabelOf(context, queue, queues.indexOfFirst { it.id == queue.id })
        queuesViewModel.delete(
            queueId = queue.id,
            onRefused = { ToastManager.show(lastQueueMessage, ToastType.INFO) },
            onDeleted = { pending ->
                ToastManager.undoable(
                    message = resources.getString(R.string.queue_deleted, label),
                    undoDescription = undoLabel,
                    onExpired = { pending.commit() },
                ) { pending.undo() }
            },
        )
    }

    pickedIds?.let { trackIds ->
        PlaylistPickerSheet(
            playlists = userPlaylists,
            trackCount = trackIds.size,
            trackIds = trackIds,
            onDismiss = { pickedIds = null },
            onPlaylistSelect = { targetId ->
                pickedIds = null
                playerViewModel.addToPlaylist(targetId, trackIds) { added ->
                    if (added > 0) {
                        val message = resources.getQuantityString(R.plurals.playlist_tracks_added_count, added, added)
                        ToastManager.show(message, ToastType.SUCCESS)
                    } else {
                        noTracks()
                    }
                }
            },
            onCreateNew = { name ->
                pickedIds = null
                saveQueue(name, trackIds)
            },
        )
    }

    editingQueue?.let { queue ->
        QueueEditorSheet(
            queue = queue,
            defaultLabel = queueLabel(queue, queues.indexOfFirst { it.id == queue.id }),
            onDismiss = { editingQueue = null },
            onSave = { name, icon ->
                queuesViewModel.edit(queue.id, name, icon)
                editingQueue = null
            },
            onDelete = {
                editingQueue = null
                deleteQueue(queue)
            },
        )
    }

    if (showQueueActions) {
        val played = playedTimelineIndices(rows.entries, currentIndex)
        val missing = unavailableTimelineIndices(rows.entries, currentIndex, unavailableTrackIds)
        QueueActionsSheet(
            trackCount = rows.entries.size,
            shuffleOn = playbackState.shuffleEnabled,
            repeatMode = playbackState.repeatMode,
            playedCount = played.size,
            missingCount = missing.size,
            onDismiss = { showQueueActions = false },
            onToggleShuffle = playerViewModel::toggleShuffle,
            onCycleRepeat = playerViewModel::cycleRepeatMode,
            onSaveAsPlaylist = {
                showQueueActions = false
                playlistName = ""
                showSaveDialog = true
            },
            onAddToPlaylist = {
                showQueueActions = false
                scope.launch {
                    val trackIds = playerViewModel.queueTrackIds()
                    if (trackIds.isEmpty()) noTracks() else pickedIds = trackIds
                }
            },
            onClearHistory = {
                showQueueActions = false
                val message =
                    context.resources.getQuantityString(R.plurals.queue_removed_played, played.size, played.size)
                removeWithUndo(played, message)
            },
            onRemoveMissing = {
                showQueueActions = false
                val message =
                    context.resources.getQuantityString(R.plurals.queue_removed_missing, missing.size, missing.size)
                removeWithUndo(missing, message)
            },
            onClear = {
                showQueueActions = false
                playerViewModel.clearQueue()?.let { snapshot ->
                    ToastManager.undoable(clearedMessage, undoLabel) { playerViewModel.restoreQueue(snapshot) }
                }
            },
        )
    }

    menuEntry?.let { entry ->
        val row = rows.positionOf(entry.timelineIndex)
        QueueEntryMenu(
            entry = entry,
            canPlayNext = playNextTarget(row, currentIndex) != null,
            canRemove = row != currentIndex,
            callbacks = trackCallbacks,
            onToggleFavorite = { playerViewModel.toggleFavorite(it.id, it.isFavorite) },
            onDismiss = { menuEntry = null },
            onPlay = { playerViewModel.skipToQueueItem(entry.timelineIndex) },
            onPlayNext = { playNext(entry) },
            onRemove = { removeWithUndo(listOf(entry.timelineIndex), removedMessage) },
        )
    }

    if (showSaveDialog) {
        val saveAsPlaylist = {
            val name = playlistName.trim()
            if (name.isNotEmpty()) {
                saveQueue(name, null)
                showSaveDialog = false
                playlistName = ""
            }
        }
        KitsuDialog(
            onDismiss = { showSaveDialog = false },
            title = stringResource(R.string.queue_save_dialog_title),
            confirm = DialogAction(
                label = stringResource(R.string.action_save),
                enabled = playlistName.isNotBlank(),
                icon = Lucide.drawable.lucide_ic_list_plus,
                onClick = saveAsPlaylist,
            ),
        ) {
            KitsuTextField(
                value = playlistName,
                onValueChange = { playlistName = it },
                label = stringResource(R.string.queue_save_dialog_hint),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { saveAsPlaylist() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Sideways, the camera cutout and a three-button bar sit at the ends of the screen.
            .windowInsetsPadding(
                WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            ),
    ) {
        TopAppBar(
            modifier = headerModifier,
            title = {
                AppBarTitle(
                    title = stringResource(R.string.queue_title),
                    subtitle = pluralStringResource(
                        R.plurals.tracks_count,
                        playbackState.queueSize,
                        playbackState.queueSize,
                    ),
                )
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_x),
                        contentDescription = stringResource(R.string.action_close),
                    )
                }
            },
            actions = {
                val shuffleOn = playbackState.shuffleEnabled
                // IconButton would overwrite the role, so the toggle sits in a container that sets it.
                ControlButton(
                    onClick = { playerViewModel.toggleShuffle() },
                    size = SHUFFLE_ICON_SIZE,
                    role = Role.Switch,
                    modifier = Modifier.semantics { toggleableState = ToggleableState(shuffleOn) },
                ) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_shuffle),
                        contentDescription = stringResource(R.string.queue_shuffle),
                        tint = if (shuffleOn) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                IconButton(onClick = { showQueueActions = true }) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                        contentDescription = stringResource(R.string.action_more),
                    )
                }
            },
        )

        if (multipleQueues) {
            QueueSwitcher(
                queues = queues,
                activeQueueId = activeQueueId,
                onSelect = queuesViewModel::switchTo,
                onCreate = queuesViewModel::createAndSwitch,
                onEdit = { editingQueue = it },
                onDelete = deleteQueue,
            )
        }

        val listState = rememberLazyListState()
        val sourceWindows by playerViewModel.queueSourceWindows.collectAsStateWithLifecycle()
        val sourceNotes by remember { derivedStateOf { sourceNotesOf(rows.entries, sourceWindows) } }

        // The queue arrives a frame after opening; sampling at launch sees an empty list and pins the top.
        LaunchedEffect(Unit) {
            val row = snapshotFlow { rows.positionOf(playbackState.currentIndex) }.first { it >= 0 }
            val viewportHeight = snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
            // The negative offset puts the playing track in the upper third with earlier rows in view.
            listState.scrollToItem(
                currentItemIndex(row, historyCollapsed),
                -(viewportHeight * CURRENT_TRACK_ANCHOR).toInt(),
            )
        }

        // Rows are matched by timeline index, so section headers between them do not shift the mapping.
        val reorderState = rememberReorderableLazyListState(listState) { from, to ->
            val fromRow = rows.positionOf(from.key)
            val toRow = rows.positionOf(to.key)
            if (fromRow >= 0 && toRow >= 0) rows.move(fromRow, toRow)
        }
        var dragStartRow by remember { mutableIntStateOf(-1) }

        val accentColor = currentRowAccent(
            artworkColors,
            appAccent = MaterialTheme.colorScheme.primary,
            background = MaterialTheme.colorScheme.background,
        )
        val currentVisible by remember {
            derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { it.key == CURRENT_KEY } }
        }
        val motion = currentMotion()

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // Drawn edge to edge under the player, so the last row scrolls clear of the gesture bar.
                contentPadding = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).asPaddingValues(),
            ) {
                if (rows.entries.isEmpty()) {
                    item(key = "empty") { EmptyQueue() }
                }

                val rowCallbacks = QueueRowCallbacks(
                    onDragStarted = { entry -> dragStartRow = rows.positionOf(entry) },
                    onDragStopped = { entry ->
                        commitQueueMove(playerViewModel, rows, dragStartRow, entry)
                        dragStartRow = -1
                    },
                    onClick = { playerViewModel.skipToQueueItem(it) },
                    onLongClick = { menuEntry = it },
                    onRemove = { entry -> removeWithUndo(listOf(entry.timelineIndex), removedMessage) },
                    onPlayNext = playNext,
                    onMove = playerViewModel::moveInQueue,
                )

                // Folded with the history, a note on its rows would sit beside nothing; the earlier part of a
                // list is still stated above the header.
                if (historyCollapsed) {
                    sourceNotes.before.filterKeys { it < currentIndex }.values.forEach { earlierNote(it, onOpenSource) }
                }

                if (currentIndex > 0) {
                    item(key = "header_prev") {
                        CollapsibleHeader(
                            text = stringResource(R.string.queue_previously_played),
                            detail = currentIndex.toString(),
                            collapsed = historyCollapsed,
                            onToggle = { queuesViewModel.setHistoryCollapsed(!historyCollapsed) },
                        )
                    }
                    if (!historyCollapsed) {
                        queueSection(
                            rows = rows.entries,
                            start = 0,
                            count = currentIndex,
                            notes = sourceNotes,
                            onOpenSource = onOpenSource,
                            reorderState = reorderState,
                            isPreviouslyPlayed = true,
                            unavailableTrackIds = unavailableTrackIds,
                            callbacks = rowCallbacks,
                            classicalTitles = classicalTitles,
                        )
                    }
                }

                if (currentIndex < rows.entries.size) {
                    item(key = "header_current") {
                        SectionHeader(text = stringResource(R.string.queue_now_playing))
                    }
                    sourceNotes.before[currentIndex]?.let { earlierNote(it, onOpenSource) }

                    item(key = CURRENT_KEY) {
                        val currentItem = rows.entries[currentIndex].mediaItem
                        NowPlayingRow(
                            title = currentItem.lineTitle(classicalTitles)
                                ?: stringResource(R.string.unknown_title),
                            artist = artistLabel(currentItem.mediaMetadata.artist?.toString()),
                            artworkUri = currentItem.mediaMetadata.artworkUri?.toString(),
                            isPlaying = playbackState.isPlaying,
                            positionFlow = playerViewModel.positionMs,
                            durationMs = playbackState.durationMs,
                            accentColor = accentColor,
                            onPlayPause = playerViewModel::playPause,
                            onLongClick = { menuEntry = rows.entries.getOrNull(currentIndex) },
                        )
                    }
                    sourceNotes.after[currentIndex]?.let { remainingNote(it, onOpenSource) }
                }

                val upNextCount = rows.entries.size - currentIndex - 1
                if (upNextCount > 0) {
                    item(key = "header_next") {
                        SectionHeader(
                            text = stringResource(R.string.queue_up_next),
                            detail = "$upNextCount · ${listeningTimeLabel(upNextDuration)}",
                        )
                    }

                    queueSection(
                        rows = rows.entries,
                        start = currentIndex + 1,
                        count = upNextCount,
                        notes = sourceNotes,
                        onOpenSource = onOpenSource,
                        reorderState = reorderState,
                        isPreviouslyPlayed = false,
                        unavailableTrackIds = unavailableTrackIds,
                        callbacks = rowCallbacks,
                        classicalTitles = classicalTitles,
                    )
                }

                item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(80.dp)) }
            }

            PillSlot(
                visible = !currentVisible && rows.entries.isNotEmpty(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                JumpToCurrentPill(
                    onClick = {
                        scope.launch {
                            val index = currentItemIndex(currentIndex, historyCollapsed)
                            val offset = -(listState.layoutInfo.viewportSize.height * CURRENT_TRACK_ANCHOR).toInt()
                            if (motion.decorates) {
                                listState.animateScrollToItem(index, offset)
                            } else {
                                listState.scrollToItem(index, offset)
                            }
                        }
                    },
                )
            }
        }
    }
}

/** Unscoped on purpose: inside the Column the ColumnScope overload would win and refuse the Box. */
@Composable
private fun PillSlot(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = currentMotion()
    AnimatedVisibility(
        visible = visible,
        enter = motion.enter(fadeIn()),
        exit = motion.exit(fadeOut()),
        modifier = modifier,
    ) { content() }
}

private fun currentItemIndex(currentRow: Int, historyCollapsed: Boolean): Int {
    val history = if (currentRow > 0) 1 + if (historyCollapsed) 0 else currentRow else 0
    return history + 1
}

private const val CURRENT_KEY = "current"

private fun queueLabelOf(context: android.content.Context, queue: QueueSummary, index: Int): String =
    queue.name.ifBlank { context.getString(R.string.queue_default_name, index + 1) }

/** Indexed by timeline index so a drag step or the playing row skips a full scan. */
@Stable
internal class QueueRows {
    val entries = mutableStateListOf<QueueEntry>()
    private val positions = HashMap<Int, Int>()

    fun positionOf(timelineIndex: Any?): Int {
        if (entries.isEmpty()) return -1
        return (timelineIndex as? Int)?.let { positions[it] } ?: -1
    }

    fun replaceWith(newEntries: List<QueueEntry>) {
        val unchanged = entries.size == newEntries.size && entries.indices.all { entries[it] == newEntries[it] }
        if (unchanged) return
        entries.clear()
        entries.addAll(newEntries)
        positions.clear()
        newEntries.forEachIndexed { row, entry -> positions[entry.timelineIndex] = row }
    }

    fun move(from: Int, to: Int) {
        entries.add(to, entries.removeAt(from))
        for (row in minOf(from, to)..maxOf(from, to)) positions[entries[row].timelineIndex] = row
    }
}

private class QueueRowCallbacks(
    val onDragStarted: (Int) -> Unit,
    val onDragStopped: (Int) -> Unit,
    val onClick: (Int) -> Unit,
    val onLongClick: (QueueEntry) -> Unit,
    val onRemove: (QueueEntry) -> Unit,
    val onPlayNext: (QueueEntry) -> Unit,
    val onMove: (from: Int, to: Int) -> Unit,
)

/** [queueRun] over `rows[start, start + count)`, cut where a long list's note sits beside a row. */
private fun LazyListScope.queueSection(
    rows: List<QueueEntry>,
    start: Int,
    count: Int,
    notes: SourceNotes,
    onOpenSource: ((PlaybackSource) -> Unit)?,
    reorderState: ReorderableLazyListState,
    isPreviouslyPlayed: Boolean,
    unavailableTrackIds: Set<Long>,
    callbacks: QueueRowCallbacks,
    classicalTitles: Boolean = false,
) {
    val end = start + count
    var from = start
    while (from < end) {
        notes.before[from]?.let { earlierNote(it, onOpenSource) }
        var to = from
        while (to + 1 < end && to !in notes.after && to + 1 !in notes.before) to++
        queueRun(
            rows,
            from..to,
            start until end,
            reorderState,
            isPreviouslyPlayed,
            unavailableTrackIds,
            callbacks,
            classicalTitles,
        )
        notes.after[to]?.let { remainingNote(it, onOpenSource) }
        from = to + 1
    }
}

/** One draggable row per entry in [run], keyed by timeline index; a row moves within its whole [section]. */
@OptIn(ExperimentalMaterial3Api::class)
private fun LazyListScope.queueRun(
    rows: List<QueueEntry>,
    run: IntRange,
    section: IntRange,
    reorderState: ReorderableLazyListState,
    isPreviouslyPlayed: Boolean,
    unavailableTrackIds: Set<Long>,
    callbacks: QueueRowCallbacks,
    classicalTitles: Boolean,
) {
    items(count = run.count(), key = { rows[run.first + it].timelineIndex }) { offset ->
        val row = run.first + offset
        val entry = rows[row]
        ReorderableItem(reorderState, key = entry.timelineIndex) { isDragging ->
            val elevation by animateDpAsState(if (isDragging) 6.dp else 0.dp, label = "queue_drag")
            // Keyed on the item: after a removal the next entry takes this timeline index and must not inherit
            // a swipe state that has gone off screen.
            key(entry.mediaItem) {
                val swipeState = rememberSwipeToDismissBoxState()
                val scope = rememberCoroutineScope()
                SwipeToDismissBox(
                    state = swipeState,
                    onDismiss = { direction ->
                        if (direction == SwipeToDismissBoxValue.StartToEnd) {
                            callbacks.onPlayNext(entry)
                            scope.launch { swipeState.reset() }
                        } else {
                            callbacks.onRemove(entry)
                        }
                    },
                    backgroundContent = { SwipeActionBackground(swipeState) },
                    enableDismissFromStartToEnd = !isDragging,
                    enableDismissFromEndToStart = !isDragging,
                ) {
                    QueueTrackItem(
                        title = entry.mediaItem.lineTitle(classicalTitles)
                            ?: stringResource(R.string.unknown_title),
                        artist = artistLabel(entry.mediaItem.mediaMetadata.artist?.toString()),
                        artworkUri = entry.mediaItem.mediaMetadata.artworkUri?.toString(),
                        duration = entry.mediaItem.mediaMetadata.durationMs ?: 0L,
                        isPreviouslyPlayed = isPreviouslyPlayed,
                        isUnavailable = entry.mediaItem.mediaId.toLongOrNull() in unavailableTrackIds,
                        onClick = { callbacks.onClick(entry.timelineIndex) },
                        onLongClick = { callbacks.onLongClick(entry) },
                        onRemove = { callbacks.onRemove(entry) },
                        modifier = Modifier.shadow(elevation),
                        dragHandleModifier = Modifier.draggableHandle(
                            onDragStarted = { callbacks.onDragStarted(entry.timelineIndex) },
                            onDragStopped = { callbacks.onDragStopped(entry.timelineIndex) },
                        ),
                        // Display positions, which is what moveInQueue takes; timeline indices differ while shuffling.
                        onMoveUp = if (row > section.first) {
                            { callbacks.onMove(row, row - 1) }
                        } else {
                            null
                        },
                        onMoveDown = if (row < section.last) {
                            { callbacks.onMove(row, row + 1) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

private fun commitQueueMove(
    playerViewModel: PlayerViewModel,
    rows: QueueRows,
    fromRow: Int,
    draggedTimelineIndex: Int,
) {
    val toRow = rows.positionOf(draggedTimelineIndex)
    if (fromRow >= 0 && toRow >= 0 && fromRow != toRow) {
        playerViewModel.moveInQueue(fromRow, toRow)
    }
}

@Composable
private fun EmptyQueue() {
    EmptyState(
        icon = lucide(Lucide.drawable.lucide_ic_list_music),
        message = stringResource(R.string.queue_empty),
    )
}

@Composable
private fun SectionHeader(text: String, detail: String? = null) {
    Row(
        modifier = Modifier
            .padding(start = 16.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(text)
        if (detail != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DETAIL_ALPHA),
            )
        }
    }
}

@Composable
private fun CollapsibleHeader(text: String, detail: String, collapsed: Boolean, onToggle: () -> Unit) {
    val rotation by animateFloatAsState(
        targetValue = if (collapsed) -90f else 0f,
        animationSpec = currentMotion().spec(androidx.compose.animation.core.spring()),
        label = "history_chevron",
    )
    val collapsedState = stringResource(if (collapsed) R.string.state_collapsed else R.string.state_expanded)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics(mergeDescendants = true) {
                heading()
                stateDescription = collapsedState
            }
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 6.dp)
            .minimumInteractiveComponentSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(text)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = detail,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DETAIL_ALPHA),
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_chevron_down),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(20.dp)
                .rotate(rotation),
        )
    }
}

@Composable
private fun JumpToCurrentPill(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_locate_fixed),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.queue_jump_to_current),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
private fun QueueActionsSheet(
    trackCount: Int,
    shuffleOn: Boolean,
    repeatMode: RepeatMode,
    playedCount: Int,
    missingCount: Int,
    onDismiss: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSaveAsPlaylist: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onClearHistory: () -> Unit,
    onRemoveMissing: () -> Unit,
    onClear: () -> Unit,
) {
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(
                title = stringResource(R.string.queue_title),
                subtitle = pluralStringResource(R.plurals.tracks_count, trackCount, trackCount),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(KitsuRadius.TILE))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_list_music),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        quickActions = listOf(
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_shuffle),
                label = stringResource(R.string.player_shuffle),
                active = shuffleOn,
                onClick = onToggleShuffle,
            ),
            QuickAction(
                icon = lucide(
                    if (repeatMode == RepeatMode.ONE) {
                        Lucide.drawable.lucide_ic_repeat_1
                    } else {
                        Lucide.drawable.lucide_ic_repeat
                    },
                ),
                label = stringResource(
                    when (repeatMode) {
                        RepeatMode.OFF -> R.string.player_repeat
                        RepeatMode.ALL -> R.string.state_repeat_all
                        RepeatMode.ONE -> R.string.state_repeat_one
                    },
                ),
                active = repeatMode != RepeatMode.OFF,
                onClick = onCycleRepeat,
            ),
        ),
    ) {
        ActionGroup {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_list_plus),
                stringResource(R.string.queue_save_as_playlist),
                onSaveAsPlaylist,
            )
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_folder_plus),
                stringResource(R.string.queue_add_to_playlist),
                onAddToPlaylist,
            )
        }
        ActionGroup {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_list_checks),
                stringResource(R.string.queue_remove_played),
                onClearHistory,
                enabled = playedCount > 0,
                subtitle = pluralStringResource(R.plurals.tracks_count, playedCount, playedCount),
            )
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_file_x),
                stringResource(R.string.queue_remove_missing),
                onRemoveMissing,
                enabled = missingCount > 0,
                subtitle = pluralStringResource(R.plurals.tracks_count, missingCount, missingCount),
            )
        }
        ActionGroup {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_trash_2),
                stringResource(R.string.queue_clear),
                onClear,
                destructive = true,
            )
        }
    }
}

/** Its tiles act on the queue; adding the track again is not offered. */
@Composable
private fun QueueEntryMenu(
    entry: QueueEntry,
    canPlayNext: Boolean,
    canRemove: Boolean,
    callbacks: QueueTrackCallbacks?,
    onToggleFavorite: (Track) -> Unit,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onRemove: () -> Unit,
) {
    val track = remember(entry) { entry.mediaItem.toTrack() }
    val handler = rememberTrackActionHandler(
        onPlayNow = { onPlay() },
        onToggleFavorite = onToggleFavorite,
        onShowFileInfo = { callbacks?.onShowFileInfo?.invoke(it) },
        onAddToPlaylist = callbacks?.onAddToPlaylist,
        navigation = callbacks?.navigation,
    )
    TrackContextMenu(
        track = track,
        handler = handler,
        onDismiss = onDismiss,
        quickActions = listOf(
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_skip_forward),
                stringResource(R.string.action_play_next),
                enabled = canPlayNext,
            ) {
                onDismiss()
                onPlayNext()
            },
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_list_x),
                stringResource(R.string.queue_remove_entry),
                enabled = canRemove,
            ) {
                onDismiss()
                onRemove()
            },
        ),
    )
}

/** The playing row has its own play button and a progress hairline. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NowPlayingRow(
    title: String,
    artist: String,
    artworkUri: String?,
    isPlaying: Boolean,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    accentColor: Color,
    onPlayPause: () -> Unit,
    onLongClick: () -> Unit,
) {
    val menuLabel = stringResource(R.string.action_more)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(ROW_SHAPE)
            .background(accentColor.copy(alpha = CURRENT_TINT))
            .combinedClickable(onClick = onPlayPause, onLongClick = onLongClick, onLongClickLabel = menuLabel),
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ControlButton(onClick = onPlayPause, size = 32.dp) {
                Icon(
                    imageVector = lucideFilled(
                        if (isPlaying) Lucide.drawable.lucide_ic_pause else Lucide.drawable.lucide_ic_play,
                    ),
                    contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                    tint = accentColor,
                    modifier = Modifier.size(24.dp),
                )
            }
            QueueCover(artworkUri)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (durationMs > 0) {
                Text(
                    text = durationMs.formatDuration(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
        RowProgress(positionFlow = positionFlow, durationMs = durationMs, color = accentColor)
    }
}

/** Reads the position in the draw phase, so the ticks repaint the line, not the row. */
@Composable
private fun RowProgress(positionFlow: StateFlow<Long>, durationMs: Long, color: Color) {
    val position = positionFlow.collectAsStateWithLifecycle()
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(PROGRESS_HEIGHT)
            .clearAndSetSemantics {},
    ) {
        val fraction = if (durationMs > 0) (position.value.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        drawRect(color.copy(alpha = PROGRESS_TRACK_ALPHA))
        drawRect(color, size = Size(size.width * fraction, size.height))
    }
}

@Composable
private fun QueueCover(artworkUri: String?) {
    val size = LocalTrackCoverSize.current * QUEUE_COVER_SHARE
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(KitsuRadius.S))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_music),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = PLACEHOLDER_ALPHA),
            modifier = Modifier.size(size / 2),
        )
        AsyncImage(
            model = artworkUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueTrackItem(
    title: String,
    artist: String,
    artworkUri: String?,
    duration: Long,
    isPreviouslyPlayed: Boolean,
    isUnavailable: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
) {
    // TalkBack cannot drag, so it gets the same two moves as actions on the row.
    val moveUpLabel = stringResource(R.string.queue_move_up)
    val moveDownLabel = stringResource(R.string.queue_move_down)
    val menuLabel = stringResource(R.string.action_more)
    val rowActions = remember(onMoveUp, onMoveDown, moveUpLabel, moveDownLabel, menuLabel) {
        listOfNotNull(
            onMoveUp?.let {
                CustomAccessibilityAction(moveUpLabel) {
                    it()
                    true
                }
            },
            onMoveDown?.let {
                CustomAccessibilityAction(moveDownLabel) {
                    it()
                    true
                }
            },
            CustomAccessibilityAction(menuLabel) {
                onLongClick()
                true
            },
        )
    }
    val contentAlpha = if (isPreviouslyPlayed || isUnavailable) 0.5f else 1f

    Row(
        modifier = modifier
            .fillMaxWidth()
            // Opaque, so the swipe's colour shows only where the row has moved away.
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 8.dp)
            .clip(ROW_SHAPE)
            // A row whose file is gone plays nothing; the menu and removal still work.
            .combinedClickable(
                onClick = { if (!isUnavailable) onClick() },
                onLongClick = onLongClick,
                onLongClickLabel = menuLabel,
            )
            .semantics { customActions = rowActions }
            .padding(end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The handle takes the drag only: no click, no ripple, hidden from TalkBack.
        Box(
            modifier = dragHandleModifier
                .minimumInteractiveComponentSize()
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_grip_vertical),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                modifier = Modifier.size(22.dp),
            )
        }

        QueueCover(artworkUri)

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                textDecoration = if (isUnavailable) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (isUnavailable) stringResource(R.string.queue_track_missing) else artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (duration > 0) {
            Text(
                text = duration.formatDuration(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
            )
        }

        IconButton(onClick = onRemove) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_x),
                contentDescription = stringResource(R.string.action_remove),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private val ROW_SHAPE = RoundedCornerShape(KitsuRadius.L)

/** Queue rows have smaller text than library rows, so the list's cover setting is scaled down. */
private const val QUEUE_COVER_SHARE = 0.8f
private const val DETAIL_ALPHA = 0.7f
private const val CURRENT_TINT = 0.12f
private const val PROGRESS_TRACK_ALPHA = 0.2f
private const val PLACEHOLDER_ALPHA = 0.5f
private val PROGRESS_HEIGHT = 2.dp
