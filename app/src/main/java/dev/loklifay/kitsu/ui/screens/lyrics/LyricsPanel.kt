package dev.loklifay.kitsu.ui.screens.lyrics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.PublishOutcome
import dev.loklifay.kitsu.domain.service.isTimed
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.KitsuSwitch
import dev.loklifay.kitsu.ui.components.common.QuickAction
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.LyricsAlignment
import dev.loklifay.kitsu.ui.viewmodels.LyricsChange
import dev.loklifay.kitsu.ui.viewmodels.LyricsDisplay
import dev.loklifay.kitsu.ui.viewmodels.LyricsEditorMode
import dev.loklifay.kitsu.ui.viewmodels.LyricsEvent
import dev.loklifay.kitsu.ui.viewmodels.LyricsSnapshot
import dev.loklifay.kitsu.ui.viewmodels.LyricsSource
import dev.loklifay.kitsu.ui.viewmodels.LyricsViewModel
import dev.loklifay.kitsu.ui.viewmodels.MAX_LYRICS_TEXT_SIZE
import dev.loklifay.kitsu.ui.viewmodels.MIN_LYRICS_TEXT_SIZE
import dev.loklifay.kitsu.ui.viewmodels.sharedLyricsViewModel
import kotlinx.coroutines.flow.Flow

/** Drawn in white on the player backdrop; editing happens on the route [onEdit] opens. */
@Composable
fun LyricsPanel(
    accentColor: Color,
    onEdit: (LyricsEditorMode) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    lyricsViewModel: LyricsViewModel = sharedLyricsViewModel(),
) {
    val lines by lyricsViewModel.lyricsLines.collectAsStateWithLifecycle()
    val currentLineIndex by lyricsViewModel.currentLineIndex.collectAsStateWithLifecycle()
    val isLoading by lyricsViewModel.isLoading.collectAsStateWithLifecycle()
    val source by lyricsViewModel.lyricsSource.collectAsStateWithLifecycle()
    val display by lyricsViewModel.display.collectAsStateWithLifecycle()
    val canPublish by lyricsViewModel.canPublish.collectAsStateWithLifecycle()
    val canEdit by lyricsViewModel.canEdit.collectAsStateWithLifecycle()
    val canExport by lyricsViewModel.canExportLrc.collectAsStateWithLifecycle()
    val isPublishing by lyricsViewModel.isPublishing.collectAsStateWithLifecycle()
    val shown by lyricsViewModel.shownLyrics.collectAsStateWithLifecycle()
    val offsetMs by lyricsViewModel.timing.offsetMs.collectAsStateWithLifecycle()
    val heldLine by lyricsViewModel.timing.held.collectAsStateWithLifecycle()
    val newerLrc by lyricsViewModel.newerLrc.collectAsStateWithLifecycle()
    var showMenu by remember { mutableStateOf(false) }
    var showPublishDialog by remember { mutableStateOf(false) }
    var showOffsetSheet by remember { mutableStateOf(false) }
    val edit by rememberUpdatedState(onEdit)
    val timed = remember(lines) { lines.isTimed() }
    // Until the derived lines catch up with a new text, the plain ones stand in for them.
    val shownLines = shown.lines.takeIf { shown.source === lines } ?: lines

    // The dialog belongs to one text and closes with it.
    LaunchedEffect(canPublish) {
        if (!canPublish) showPublishDialog = false
    }

    LyricsEvents(
        events = lyricsViewModel.events,
        onUndo = lyricsViewModel::restore,
        onPublish = { showPublishDialog = false },
    )

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LyricsSourcePill(source = source, color = Color.White.copy(alpha = HEADER_ALPHA))
            if (timed && offsetMs != 0L) {
                Spacer(modifier = Modifier.width(8.dp))
                LyricsOffsetPill(
                    offsetMs = offsetMs,
                    color = Color.White.copy(alpha = HEADER_ALPHA),
                    onClick = { showOffsetSheet = true },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = { edit(LyricsEditorMode.SEARCH) }) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_search),
                    contentDescription = stringResource(R.string.lyrics_search_online),
                    tint = Color.White.copy(alpha = HEADER_ALPHA),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = { showMenu = true }) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                    contentDescription = stringResource(R.string.action_more),
                    tint = Color.White.copy(alpha = HEADER_ALPHA),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_x),
                    contentDescription = stringResource(R.string.lyrics_close_panel),
                    tint = Color.White.copy(alpha = HEADER_ALPHA),
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (newerLrc && !isLoading) {
            NewerLrcBanner(
                accentColor = accentColor,
                onShow = lyricsViewModel::revertToSource,
                onKeep = lyricsViewModel::keepOwnLyrics,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = accentColor)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.lyrics_searching),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = HEADER_ALPHA),
                    )
                }

                lines.isEmpty() -> PanelEmptyState(
                    onSearchOnline = lyricsViewModel::searchOnline,
                    onPick = { edit(LyricsEditorMode.SEARCH) },
                    onType = { edit(LyricsEditorMode.EDIT) }.takeIf { canEdit },
                )

                else -> SyncedLyricsDisplay(
                    lines = shownLines,
                    currentLineIndex = currentLineIndex,
                    accentColor = accentColor,
                    baseColor = Color.White,
                    display = display,
                    onLineClick = lyricsViewModel::seekToLine,
                    onLineLongClick = lyricsViewModel.timing::hold,
                    positionFlow = lyricsViewModel.positionMs,
                    offsetMs = offsetMs,
                )
            }
        }
    }

    if (showMenu) {
        LyricsMenu(
            hasLines = lines.isNotEmpty(),
            canEdit = canEdit,
            ownVersion = source == LyricsSource.USER,
            canExport = canExport,
            canPublish = canPublish,
            display = display,
            extras = LyricsExtras(
                hasTranslation = shown.hasTranslation,
                canRomanize = shown.canRomanize,
                offsetMs = offsetMs.takeIf { timed },
            ),
            onDismiss = { showMenu = false },
            onAction = { action ->
                showMenu = false
                when (action) {
                    LyricsMenuAction.FIND_AUTOMATICALLY -> lyricsViewModel.searchOnline()
                    LyricsMenuAction.PICK -> edit(LyricsEditorMode.SEARCH)
                    LyricsMenuAction.EDIT -> edit(LyricsEditorMode.EDIT)
                    LyricsMenuAction.SYNC -> edit(LyricsEditorMode.SYNC)
                    LyricsMenuAction.EXPORT -> lyricsViewModel.exportLrc()
                    LyricsMenuAction.PUBLISH -> showPublishDialog = true
                    LyricsMenuAction.OFFSET -> showOffsetSheet = true
                    LyricsMenuAction.REVERT -> lyricsViewModel.revertToSource()
                }
            },
            onDisplay = lyricsViewModel::updateDisplay,
        )
    }

    if (showOffsetSheet) {
        LyricsOffsetSheet(
            offsetMs = offsetMs,
            onNudge = lyricsViewModel.timing::nudgeOffset,
            onReset = {
                lyricsViewModel.timing.setOffset(0L)
                showOffsetSheet = false
            },
            onDismiss = { showOffsetSheet = false },
        )
    }

    heldLine?.let { held ->
        LyricsLineSheet(
            held = held,
            canEdit = canEdit,
            onRetime = lyricsViewModel.timing::retimeHeld,
            onNudge = lyricsViewModel.timing::nudgeHeld,
            onDismiss = lyricsViewModel.timing::release,
        )
    }

    if (showPublishDialog) {
        KitsuDialog(
            onDismiss = { if (!isPublishing) showPublishDialog = false },
            title = stringResource(R.string.lyrics_publish_title),
            confirm = DialogAction(
                label = stringResource(R.string.lyrics_publish_confirm),
                busy = isPublishing,
                icon = Lucide.drawable.lucide_ic_cloud_upload,
                onClick = lyricsViewModel::publishToLrclib,
            ),
            dismiss = DialogAction(
                label = stringResource(R.string.action_cancel),
                enabled = !isPublishing,
                onClick = { showPublishDialog = false },
            ),
        ) {
            DialogMessage(stringResource(R.string.lyrics_publish_message))
        }
    }
}

@Composable
internal fun LyricsEvents(events: Flow<LyricsEvent>, onUndo: (LyricsSnapshot) -> Unit, onPublish: () -> Unit = {}) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val published by rememberUpdatedState(onPublish)
    val undo by rememberUpdatedState(onUndo)
    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                LyricsEvent.ExportSuccess ->
                    ToastManager.show(resources.getString(R.string.lyrics_export_success), ToastType.SUCCESS)

                LyricsEvent.ExportFailed ->
                    ToastManager.show(resources.getString(R.string.lyrics_export_failed), ToastType.ERROR)

                LyricsEvent.NotSaved ->
                    ToastManager.show(resources.getString(R.string.lyrics_not_saved), ToastType.ERROR)

                is LyricsEvent.Undoable -> ToastManager.undoable(
                    message = when (val change = event.change) {
                        LyricsChange.Applied -> resources.getString(R.string.lyrics_applied)

                        LyricsChange.Reverted -> resources.getString(R.string.lyrics_reverted)

                        LyricsChange.LinesRetimed -> resources.getString(R.string.lyrics_lines_retimed)

                        is LyricsChange.Offset ->
                            resources.getString(R.string.lyrics_offset_set, offsetText(context, change.offsetMs))
                    },
                    undoDescription = resources.getString(R.string.action_undo),
                    onUndo = { undo(event.before) },
                )

                is LyricsEvent.Published -> {
                    published()
                    when (event.outcome) {
                        PublishOutcome.Published ->
                            ToastManager.show(resources.getString(R.string.lyrics_publish_success), ToastType.SUCCESS)

                        PublishOutcome.Rejected ->
                            ToastManager.show(resources.getString(R.string.lyrics_publish_rejected), ToastType.ERROR)

                        PublishOutcome.Unreachable ->
                            ToastManager.show(resources.getString(R.string.lyrics_publish_unreachable), ToastType.ERROR)
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelEmptyState(onSearchOnline: () -> Unit, onPick: () -> Unit, onType: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_mic_vocal),
            contentDescription = null,
            tint = Color.White.copy(alpha = HEADER_ALPHA),
            modifier = Modifier.size(28.dp),
        )
        Text(
            text = stringResource(R.string.lyrics_not_found),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = HEADER_ALPHA),
            textAlign = TextAlign.Center,
        )
        // As wide as the widest action, the way EmptyState stacks them.
        Column(
            modifier = Modifier.width(IntrinsicSize.Max),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EmptyStateAction(
                label = stringResource(R.string.lyrics_find_online),
                onClick = onSearchOnline,
                icon = Lucide.drawable.lucide_ic_cloud_download,
            )
            EmptyStateAction(
                label = stringResource(R.string.lyrics_search),
                onClick = onPick,
                icon = Lucide.drawable.lucide_ic_search,
                primary = false,
            )
            if (onType != null) {
                EmptyStateAction(
                    label = stringResource(R.string.lyrics_enter_manually),
                    onClick = onType,
                    icon = Lucide.drawable.lucide_ic_keyboard,
                    primary = false,
                )
            }
        }
    }
}

private enum class LyricsMenuAction { FIND_AUTOMATICALLY, PICK, EDIT, SYNC, EXPORT, PUBLISH, OFFSET, REVERT }

/** A null [offsetMs] means text without timestamps. */
private data class LyricsExtras(val hasTranslation: Boolean, val canRomanize: Boolean, val offsetMs: Long?)

@Composable
private fun LyricsMenu(
    hasLines: Boolean,
    canEdit: Boolean,
    ownVersion: Boolean,
    canExport: Boolean,
    canPublish: Boolean,
    display: LyricsDisplay,
    extras: LyricsExtras,
    onDismiss: () -> Unit,
    onAction: (LyricsMenuAction) -> Unit,
    onDisplay: (LyricsDisplay) -> Unit,
) {
    val textSizePercent = display.textSizePercent
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(
                title = stringResource(R.string.player_lyrics),
                subtitle = stringResource(R.string.lyrics_text_size_value, textSizePercent),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(KitsuRadius.TILE))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_mic_vocal),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        quickActions = listOf(
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_a_arrow_down),
                label = stringResource(R.string.lyrics_text_smaller),
                enabled = textSizePercent > MIN_LYRICS_TEXT_SIZE,
            ) { onDisplay(display.copy(textSizePercent = textSizePercent - TEXT_SIZE_STEP)) },
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_a_arrow_up),
                label = stringResource(R.string.lyrics_text_larger),
                enabled = textSizePercent < MAX_LYRICS_TEXT_SIZE,
            ) { onDisplay(display.copy(textSizePercent = textSizePercent + TEXT_SIZE_STEP)) },
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_text_align_center),
                label = stringResource(R.string.lyrics_align_center),
                active = display.alignment == LyricsAlignment.CENTER,
            ) { onDisplay(display.copy(alignment = LyricsAlignment.CENTER)) },
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_text_align_start),
                label = stringResource(R.string.lyrics_align_start),
                active = display.alignment == LyricsAlignment.START,
            ) { onDisplay(display.copy(alignment = LyricsAlignment.START)) },
        ),
    ) {
        if (extras.hasTranslation || extras.canRomanize || extras.offsetMs != null) {
            ActionGroup {
                if (extras.hasTranslation) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_languages),
                        stringResource(R.string.lyrics_show_translation),
                        onClick = { onDisplay(display.copy(showTranslation = !display.showTranslation)) },
                        trailing = { KitsuSwitch(checked = display.showTranslation, onCheckedChange = null) },
                    )
                }
                if (extras.canRomanize) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_case_sensitive),
                        stringResource(R.string.lyrics_romanize),
                        subtitle = stringResource(R.string.lyrics_romanize_hint),
                        onClick = { onDisplay(display.copy(romanize = !display.romanize)) },
                        trailing = { KitsuSwitch(checked = display.romanize, onCheckedChange = null) },
                    )
                }
                extras.offsetMs?.let { offsetMs ->
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_timer_reset),
                        stringResource(R.string.lyrics_offset_title),
                        subtitle = stringResource(R.string.lyrics_offset_hint),
                        onClick = { onAction(LyricsMenuAction.OFFSET) },
                        trailing = {
                            Text(
                                text = offsetLabel(offsetMs),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }
        }
        ActionGroup {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_cloud_download),
                stringResource(R.string.lyrics_find_online),
                onClick = { onAction(LyricsMenuAction.FIND_AUTOMATICALLY) },
            )
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_search),
                stringResource(R.string.lyrics_search_online),
                onClick = { onAction(LyricsMenuAction.PICK) },
            )
        }
        if (canEdit) {
            ActionGroup {
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_pencil),
                    stringResource(R.string.lyrics_edit),
                    onClick = { onAction(LyricsMenuAction.EDIT) },
                )
                if (hasLines) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_timer),
                        stringResource(R.string.lyrics_sync),
                        onClick = { onAction(LyricsMenuAction.SYNC) },
                    )
                }
                if (ownVersion) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_history),
                        stringResource(R.string.lyrics_revert),
                        subtitle = stringResource(R.string.lyrics_revert_hint),
                        onClick = { onAction(LyricsMenuAction.REVERT) },
                    )
                }
            }
        }
        if (hasLines && (canExport || canPublish)) {
            ActionGroup {
                if (canExport) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_file_output),
                        stringResource(R.string.lyrics_export_lrc),
                        subtitle = stringResource(R.string.lyrics_export_hint),
                        onClick = { onAction(LyricsMenuAction.EXPORT) },
                    )
                }
                if (canPublish) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_cloud_upload),
                        stringResource(R.string.lyrics_publish),
                        onClick = { onAction(LyricsMenuAction.PUBLISH) },
                    )
                }
            }
        }
    }
}

/** A newer `.lrc` hides the user's own version: showing it drops theirs (undoable), keeping theirs stops asking. */
@Composable
private fun NewerLrcBanner(accentColor: Color, onShow: () -> Unit, onKeep: () -> Unit) {
    val content = Color.White.copy(alpha = HEADER_ALPHA)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = PILL_ALPHA))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_file_text),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.lyrics_newer_lrc),
                style = MaterialTheme.typography.bodyMedium,
                color = content,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BannerButton(stringResource(R.string.lyrics_newer_lrc_show), accentColor, Color.Black, onShow)
            BannerButton(
                label = stringResource(R.string.lyrics_newer_lrc_keep),
                background = Color.White.copy(alpha = PILL_ALPHA),
                content = content,
                onClick = onKeep,
            )
        }
    }
}

@Composable
private fun BannerButton(label: String, background: Color, content: Color, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = content,
        modifier = Modifier
            .clip(CircleShape)
            .background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun LyricsOffsetPill(offsetMs: Long, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = PILL_ALPHA))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_timer_reset),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = offsetLabel(offsetMs), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

private const val HEADER_ALPHA = 0.75f
private const val PILL_ALPHA = 0.14f
private const val TEXT_SIZE_STEP = 10
