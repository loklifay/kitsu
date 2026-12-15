package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.KeepRule
import dev.loklifay.kitsu.domain.service.keptCopy
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.LocalTrackDeleter
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.FactPill
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.MiniSeekBar
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.components.common.rememberFileFacts
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.AuditionState
import dev.loklifay.kitsu.ui.viewmodels.DeletionPlan
import dev.loklifay.kitsu.ui.viewmodels.DuplicateGroup
import dev.loklifay.kitsu.ui.viewmodels.DuplicateMode
import dev.loklifay.kitsu.ui.viewmodels.DuplicatesViewModel
import dev.loklifay.kitsu.util.audioFormatName
import dev.loklifay.kitsu.util.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * The library's duplicate copies, grouped. By tags leaves the choice to the ear; by content lists only
 * byte-identical files, where deleting all but one loses nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(onNavigateBack: () -> Unit = {}, viewModel: DuplicatesViewModel = hiltViewModel()) {
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val scan by viewModel.scanState.collectAsStateWithLifecycle()
    val plan by viewModel.plan.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val audition by viewModel.audition.state.collectAsStateWithLifecycle()
    val modes = DuplicateMode.entries
    val deleter = LocalTrackDeleter.current
    val resources = LocalResources.current
    val delete: (List<Track>) -> Unit = { tracks ->
        viewModel.deleteCopies(tracks, deleter::delete) { kept ->
            ToastManager.show(
                resources.getQuantityString(R.plurals.duplicates_changed_kept, kept, kept),
                ToastType.WARNING,
            )
        }
    }
    var showRules by remember { mutableStateOf(false) }
    var showFolders by remember { mutableStateOf(false) }
    // A search by tags is over in a moment; its progress card would only flash, so it waits first.
    var showProgress by remember { mutableStateOf(false) }
    LaunchedEffect(scan.running) {
        showProgress = false
        if (scan.running) {
            delay(PROGRESS_DELAY_MS)
            showProgress = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.duplicates_title)) },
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
        bottomBar = {
            val current = plan
            AnimatedVisibility(
                visible = current != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                if (current != null) {
                    PlanBar(
                        plan = current,
                        groups = groups,
                        onCancel = viewModel::cancelPlan,
                        onDelete = { tracks ->
                            viewModel.audition.stop()
                            delete(tracks)
                            viewModel.cancelPlan()
                        },
                    )
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SlidingSegmentedControl(
                    options = modes.map { stringResource(it.labelRes) },
                    icons = modes.map { lucide(it.iconRes) },
                    selectedIndex = modes.indexOf(mode),
                    onSelect = { viewModel.search(modes[it]) },
                )
                Text(
                    text = stringResource(mode.descriptionRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                AnimatedVisibility(visible = scan.running && showProgress, enter = fadeIn(), exit = fadeOut()) {
                    ScanProgress(done = scan.done, total = scan.total)
                }
                if (groups.isNotEmpty() && !scan.running && plan == null) {
                    FilledTonalButton(
                        onClick = { showRules = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_list_checks),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.duplicates_choose_keep))
                    }
                }
            }

            when {
                scan.running && groups.isEmpty() -> Unit

                groups.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = lucide(Lucide.drawable.lucide_ic_copy_check),
                        message = stringResource(R.string.duplicates_empty),
                    )
                }

                else -> LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = LocalBottomOverlayPadding.current,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(groups, key = { group -> group.key }) { group ->
                        DuplicateGroupCard(
                            group = group.tracks,
                            marked = plan?.marked,
                            onToggleMark = { trackId -> viewModel.toggleMark(group, trackId) },
                            onDelete = { track -> delete(listOf(track)) },
                            listening = ListeningRow(
                                state = audition,
                                progress = viewModel.audition.progress,
                                onToggle = viewModel.audition::toggle,
                                onSeek = viewModel.audition::seekTo,
                                onStop = viewModel.audition::stop,
                            ),
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
    if (showRules) {
        KeepRuleSheet(
            onPick = { rule ->
                showRules = false
                if (rule == KeepRule.IN_FOLDER) showFolders = true else viewModel.planBy(rule)
            },
            onDismiss = { showRules = false },
        )
    }
    if (showFolders) {
        FolderChoiceSheet(
            folders = folders,
            onPick = { folder ->
                showFolders = false
                viewModel.planBy(KeepRule.IN_FOLDER, folder)
            },
            onDismiss = { showFolders = false },
        )
    }
}

private const val PROGRESS_DELAY_MS = 400L

private val KeepRule.labelRes: Int
    get() = when (this) {
        KeepRule.BEST_QUALITY -> R.string.duplicates_keep_best
        KeepRule.IN_FOLDER -> R.string.duplicates_keep_folder
        KeepRule.SHORTEST_PATH -> R.string.duplicates_keep_short
        KeepRule.LONGEST_PATH -> R.string.duplicates_keep_long
        KeepRule.OLDEST -> R.string.duplicates_keep_oldest
        KeepRule.NEWEST -> R.string.duplicates_keep_newest
    }

private val KeepRule.iconRes: Int
    get() = when (this) {
        KeepRule.BEST_QUALITY -> Lucide.drawable.lucide_ic_award
        KeepRule.IN_FOLDER -> Lucide.drawable.lucide_ic_folder_check
        KeepRule.SHORTEST_PATH -> Lucide.drawable.lucide_ic_minimize_2
        KeepRule.LONGEST_PATH -> Lucide.drawable.lucide_ic_maximize_2
        KeepRule.OLDEST -> Lucide.drawable.lucide_ic_calendar_arrow_up
        KeepRule.NEWEST -> Lucide.drawable.lucide_ic_calendar_arrow_down
    }

/** Which copy each group keeps; the rest are only marked, nothing is deleted from here. */
@Composable
private fun KeepRuleSheet(onPick: (KeepRule) -> Unit, onDismiss: () -> Unit) {
    ActionSheet(
        onDismiss = onDismiss,
        header = { SheetTitle(stringResource(R.string.duplicates_keep_title)) },
    ) {
        Text(
            text = stringResource(R.string.duplicates_keep_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        ActionGroup {
            KeepRule.entries.forEach { rule ->
                ActionRow(
                    icon = lucide(rule.iconRes),
                    label = stringResource(rule.labelRes),
                    onClick = { onPick(rule) },
                )
            }
        }
    }
}

@Composable
private fun FolderChoiceSheet(folders: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    ActionSheet(
        onDismiss = onDismiss,
        header = { SheetTitle(stringResource(R.string.duplicates_pick_folder)) },
    ) {
        ActionGroup {
            folders.forEach { folder ->
                ActionRow(icon = lucide(Lucide.drawable.lucide_ic_folder), label = folder, onClick = { onPick(folder) })
            }
        }
    }
}

/** What the plan would delete, and the one button that does it. */
@Composable
private fun PlanBar(
    plan: DeletionPlan,
    groups: List<DuplicateGroup>,
    onCancel: () -> Unit,
    onDelete: (List<Track>) -> Unit,
) {
    val fileFacts = rememberFileFacts()
    val marked = groups.flatMap { it.tracks }.filter { it.id in plan.marked }
    val deleter = LocalTrackDeleter.current
    var confirm by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = lucide(plan.rule.iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = plan.folder ?: stringResource(plan.rule.labelRes),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                    Text(
                        text = stringResource(R.string.duplicates_plan_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            DialogActionRow(
                confirm = DialogAction(
                    label = pluralStringResource(
                        R.plurals.duplicates_delete_marked,
                        marked.size,
                        marked.size,
                        fileFacts.fileSize(marked.sumOf { it.fileSize }),
                    ),
                    enabled = marked.isNotEmpty(),
                    destructive = true,
                    onClick = { if (deleter.confirmsInApp) confirm = true else onDelete(marked) },
                ),
                dismiss = DialogAction(stringResource(R.string.action_cancel), onClick = onCancel),
            )
        }
    }
    if (confirm && marked.isNotEmpty()) {
        KitsuDialog(
            onDismiss = { confirm = false },
            title = stringResource(R.string.duplicates_delete_marked_title),
            icon = lucide(Lucide.drawable.lucide_ic_trash_2),
            confirm = DialogAction(
                stringResource(R.string.action_delete),
                destructive = true,
                icon = Lucide.drawable.lucide_ic_trash_2,
            ) {
                confirm = false
                onDelete(marked)
            },
        ) {
            DialogMessage(
                pluralStringResource(
                    R.plurals.duplicates_delete_marked_message,
                    marked.size,
                    marked.size,
                    fileFacts.fileSize(marked.sumOf { it.fileSize }),
                ),
            )
        }
    }
}

private val DuplicateMode.labelRes: Int
    get() = when (this) {
        DuplicateMode.TAGS -> R.string.duplicates_by_tags
        DuplicateMode.CONTENT -> R.string.duplicates_by_content
    }

private val DuplicateMode.descriptionRes: Int
    get() = when (this) {
        DuplicateMode.TAGS -> R.string.duplicates_by_tags_desc
        DuplicateMode.CONTENT -> R.string.duplicates_by_content_desc
    }

private val DuplicateMode.iconRes: Int
    get() = when (this) {
        DuplicateMode.TAGS -> Lucide.drawable.lucide_ic_tags
        DuplicateMode.CONTENT -> Lucide.drawable.lucide_ic_file_music
    }

@Composable
private fun ScanProgress(done: Int, total: Int) {
    Surface(shape = RoundedCornerShape(KitsuRadius.XL), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(R.string.duplicates_hashing, done, total),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            val barModifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
            if (total > 0) {
                LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = barModifier)
            } else {
                LinearProgressIndicator(modifier = barModifier)
            }
        }
    }
}

/**
 * One set of copies. Each row can be deleted on its own; the last survivor is what stays. With a plan
 * ([marked] not null) the rows show what stays and what goes instead, and a tap flips a copy.
 */
@Composable
private fun DuplicateGroupCard(
    group: List<Track>,
    marked: Set<Long>?,
    onToggleMark: (Long) -> Unit,
    onDelete: (Track) -> Unit,
    listening: ListeningRow,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember { mutableStateOf<Track?>(null) }
    val deleter = LocalTrackDeleter.current
    val bestId = remember(group) { keptCopy(group, KeepRule.BEST_QUALITY)?.id }

    Surface(
        shape = RoundedCornerShape(KitsuRadius.XXL),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = group.first().title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.width(8.dp))
                FactPill(pluralStringResource(R.plurals.duplicates_copies, group.size, group.size))
            }

            group.forEach { track ->
                CopyRow(
                    track = track,
                    best = track.id == bestId,
                    onDelete = { if (deleter.confirmsInApp) confirmDelete = track else onDelete(track) },
                    planMark = marked?.let { track.id in it },
                    onToggleMark = { onToggleMark(track.id) },
                    listening = listening,
                )
            }
        }
    }

    // The copies share a title, so only the path says which one is about to go.
    confirmDelete?.let { track ->
        KitsuDialog(
            onDismiss = { confirmDelete = null },
            title = stringResource(R.string.delete_track_title),
            icon = lucide(Lucide.drawable.lucide_ic_trash_2),
            confirm = DialogAction(
                stringResource(R.string.action_delete),
                destructive = true,
                icon = Lucide.drawable.lucide_ic_trash_2,
            ) {
                if (listening.state.trackId == track.id) listening.onStop()
                onDelete(track)
                confirmDelete = null
            },
        ) {
            DialogMessage(stringResource(R.string.delete_track_message, track.filePath))
        }
    }
}

/**
 * What tells two copies apart at a glance: where it lives, its length, bitrate and size. [planMark]
 * is null outside a plan, else whether the plan deletes this copy.
 */
@Composable
private fun CopyRow(
    track: Track,
    best: Boolean,
    onDelete: () -> Unit,
    planMark: Boolean?,
    onToggleMark: () -> Unit,
    listening: ListeningRow,
) {
    val isHeard = listening.state.trackId == track.id
    Column {
        val fileFacts = rememberFileFacts()
        val goes = planMark == true
        val tint by animateColorAsState(
            when (planMark) {
                null -> MaterialTheme.colorScheme.onSurfaceVariant
                true -> MaterialTheme.colorScheme.error
                false -> MaterialTheme.colorScheme.primary
            },
            label = "copy_mark",
        )
        val markState = stringResource(if (goes) R.string.duplicates_copy_goes else R.string.duplicates_copy_stays)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (planMark != null) {
                        Modifier
                            .toggleable(value = !goes, role = Role.Checkbox, onValueChange = { onToggleMark() })
                            .semantics { stateDescription = markState }
                    } else {
                        Modifier
                    },
                )
                .alpha(if (goes) GONE_ALPHA else 1f)
                .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = lucide(
                    when (planMark) {
                        null -> Lucide.drawable.lucide_ic_folder
                        true -> Lucide.drawable.lucide_ic_trash_2
                        false -> Lucide.drawable.lucide_ic_circle_check
                    },
                ),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = track.filePath,
                    style = MaterialTheme.typography.bodyMedium,
                    textDecoration = if (goes) TextDecoration.LineThrough else null,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (best) BestPill()
                    audioFormatName(track.fileName, track.mimeType)?.let { FactPill(it) }
                    FactPill(track.duration.formatDuration())
                    track.bitrate?.takeIf { it > 0 }?.let { FactPill(fileFacts.bitrate(it)) }
                    track.sampleRate?.takeIf { it > 0 }?.let { FactPill(fileFacts.sampleRate(it)) }
                    FactPill(fileFacts.fileSize(track.fileSize))
                }
            }
            IconButton(onClick = { listening.onToggle(track) }) {
                val playing = isHeard && listening.state.playing
                Icon(
                    imageVector = lucideFilled(
                        if (playing) Lucide.drawable.lucide_ic_pause else Lucide.drawable.lucide_ic_play,
                    ),
                    contentDescription = stringResource(if (playing) R.string.player_pause else R.string.player_play),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (planMark == null) {
                IconButton(
                    onClick = {
                        if (isHeard) listening.onStop()
                        onDelete()
                    },
                ) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_trash_2),
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = isHeard,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            ListeningBar(progress = listening.progress, durationMs = track.duration, onSeek = listening.onSeek)
        }
    }
}

/** The listening controls a copy row needs; [progress] is read only by the bar of the row playing. */
private class ListeningRow(
    val state: AuditionState,
    val progress: StateFlow<Float>,
    val onToggle: (Track) -> Unit,
    val onSeek: (Float) -> Unit,
    val onStop: () -> Unit,
)

@Composable
private fun ListeningBar(progress: StateFlow<Float>, durationMs: Long, onSeek: (Float) -> Unit) {
    val position = progress.collectAsStateWithLifecycle()
    MiniSeekBar(
        positionMs = { (position.value * durationMs).toLong() },
        durationMs = durationMs,
        onSeek = { ms -> if (durationMs > 0) onSeek(ms.toFloat() / durationMs) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 46.dp, end = 16.dp, bottom = 4.dp),
    )
}

/** The copy "best quality" would keep: the highest bitrate, then the largest file. */
@Composable
private fun BestPill() {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_award),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(12.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.duplicates_best_copy),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

private const val GONE_ALPHA = 0.55f
