package dev.loklifay.kitsu.ui.screens.player.components

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.BookmarkMark
import dev.loklifay.kitsu.util.formatDuration
import kotlinx.coroutines.flow.StateFlow

private class BookmarkColor(val argb: Int, @param:StringRes val name: Int)

private val BOOKMARK_COLORS = listOf(
    BookmarkColor(0xFF4CAF50.toInt(), R.string.color_green),
    BookmarkColor(0xFF2196F3.toInt(), R.string.color_blue),
    BookmarkColor(0xFFF44336.toInt(), R.string.color_red),
    BookmarkColor(0xFFFF9800.toInt(), R.string.color_orange),
    BookmarkColor(0xFF9C27B0.toInt(), R.string.color_purple),
    BookmarkColor(0xFFFFEB3B.toInt(), R.string.color_yellow),
    BookmarkColor(0xFF00BCD4.toInt(), R.string.color_cyan),
    BookmarkColor(0xFFE91E63.toInt(), R.string.color_pink),
)

/** A zone that holds [positionMs], else the last point already passed; null before the first one. */
fun activeBookmarkId(bookmarks: List<AudioBookmarkEntity>, positionMs: Long): Long? {
    bookmarks.firstOrNull { zone ->
        val end = zone.endPositionMs ?: return@firstOrNull false
        positionMs in zone.positionMs..end
    }?.let { return it.id }
    return bookmarks
        .filter { it.endPositionMs == null && it.positionMs <= positionMs }
        .maxByOrNull { it.positionMs }
        ?.id
}

private data class BookmarkDraft(val label: String, val color: Int, val positionMs: Long, val endMs: Long?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(
    bookmarks: List<AudioBookmarkEntity>,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    trackId: Long?,
    captureMark: () -> BookmarkMark?,
    onAddBookmark: (trackId: Long, positionMs: Long, endMs: Long?, label: String, color: Int) -> Unit,
    onUpdateBookmark: (opened: AudioBookmarkEntity, edited: AudioBookmarkEntity) -> Unit,
    onDeleteBookmark: (AudioBookmarkEntity) -> Unit,
    onJumpToBookmark: (AudioBookmarkEntity) -> Unit,
    onLoopFrom: (AudioBookmarkEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    // Captured when "+" is pressed, not on confirm, as the spot being heard.
    // Dialogs are dropped with their track: its duration bounds them and their actions would hit the next one.
    var addingAt by remember(trackId) { mutableStateOf<BookmarkMark?>(null) }
    var editingBookmark by remember(trackId) { mutableStateOf<AudioBookmarkEntity?>(null) }
    var menuBookmark by remember(trackId) { mutableStateOf<AudioBookmarkEntity?>(null) }
    val startAdding = { addingAt = captureMark()?.takeIf { it.trackId == trackId } }

    val position = positionFlow.collectAsStateWithLifecycle()
    val currentBookmarks by rememberUpdatedState(bookmarks)
    // derivedStateOf: ticks recompose the sheet only when the highlight moves.
    val activeId by remember { derivedStateOf { activeBookmarkId(currentBookmarks, position.value) } }

    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_bookmark),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                SheetTitle(stringResource(R.string.bookmark_bookmarks), modifier = Modifier.weight(1f))
                if (bookmarks.isNotEmpty()) {
                    KitsuChip(
                        label = stringResource(R.string.bookmark_add_short),
                        selected = true,
                        onClick = startAdding,
                        icon = Lucide.drawable.lucide_ic_plus,
                        role = Role.Button,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (bookmarks.isEmpty()) {
                EmptyState(
                    icon = lucide(Lucide.drawable.lucide_ic_bookmark),
                    message = stringResource(R.string.bookmark_no_bookmarks),
                ) {
                    EmptyStateAction(
                        label = stringResource(R.string.bookmark_add_here),
                        onClick = startAdding,
                        icon = Lucide.drawable.lucide_ic_bookmark_plus,
                    )
                }
            } else {
                ActionGroup {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(bookmarks, key = { it.id }) { bookmark ->
                            BookmarkItem(
                                bookmark = bookmark,
                                active = bookmark.id == activeId,
                                onClick = { onJumpToBookmark(bookmark) },
                                onMenu = { menuBookmark = bookmark },
                            )
                        }
                    }
                }
            }
        }
    }

    menuBookmark?.let { bookmark ->
        BookmarkActions(
            bookmark = bookmark,
            onDismiss = { menuBookmark = null },
            onEdit = {
                menuBookmark = null
                editingBookmark = bookmark
            },
            onLoopFrom = {
                menuBookmark = null
                onLoopFrom(bookmark)
            },
            onDelete = {
                menuBookmark = null
                onDeleteBookmark(bookmark)
            },
        )
    }

    addingAt?.let { mark ->
        BookmarkDialog(
            title = stringResource(R.string.bookmark_new),
            confirmLabel = stringResource(R.string.action_add),
            initial = BookmarkDraft("", BOOKMARK_COLORS.first().argb, positionMs = mark.positionMs, endMs = null),
            durationMs = durationMs,
            onConfirm = { draft ->
                onAddBookmark(mark.trackId, draft.positionMs, draft.endMs, draft.label, draft.color)
                addingAt = null
            },
            onDismiss = { addingAt = null },
        )
    }

    editingBookmark?.let { bookmark ->
        BookmarkDialog(
            title = stringResource(R.string.bookmark_edit),
            confirmLabel = stringResource(R.string.action_save),
            initial = BookmarkDraft(bookmark.label, bookmark.color, bookmark.positionMs, bookmark.endPositionMs),
            durationMs = durationMs,
            onConfirm = { draft ->
                onUpdateBookmark(
                    bookmark,
                    bookmark.copy(
                        label = draft.label,
                        color = draft.color,
                        positionMs = draft.positionMs,
                        endPositionMs = draft.endMs,
                    ),
                )
                editingBookmark = null
            },
            onDismiss = { editingBookmark = null },
        )
    }
}

@Composable
private fun bookmarkLabel(bookmark: AudioBookmarkEntity): String =
    // The A-B zone is saved without a label so its name follows the interface language.
    bookmark.label.ifEmpty {
        stringResource(
            if (bookmark.endPositionMs != null) R.string.bookmark_ab_loop else R.string.bookmark_default_label,
        )
    }

private fun bookmarkSpan(bookmark: AudioBookmarkEntity): String =
    bookmark.positionMs.formatDuration() + (bookmark.endPositionMs?.let { " – ${it.formatDuration()}" } ?: "")

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookmarkItem(bookmark: AudioBookmarkEntity, active: Boolean, onClick: () -> Unit, onMenu: () -> Unit) {
    val menuLabel = stringResource(R.string.action_more)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.M))
            .background(if (active) MaterialTheme.colorScheme.primary.copy(alpha = ACTIVE_ALPHA) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onMenu, onLongClickLabel = menuLabel)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(menuLabel) {
                        onMenu()
                        true
                    },
                )
            }
            .heightIn(min = 56.dp)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(Color(bookmark.color)),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = bookmarkLabel(bookmark),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = bookmarkSpan(bookmark),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        IconButton(onClick = onMenu) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                contentDescription = menuLabel,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun BookmarkActions(
    bookmark: AudioBookmarkEntity,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onLoopFrom: () -> Unit,
    onDelete: () -> Unit,
) {
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(title = bookmarkLabel(bookmark), subtitle = bookmarkSpan(bookmark)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(KitsuRadius.TILE))
                        .background(Color(bookmark.color).copy(alpha = DOT_TILE_ALPHA)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_bookmark),
                        contentDescription = null,
                        tint = Color(bookmark.color),
                    )
                }
            }
        },
    ) {
        ActionGroup {
            ActionRow(lucide(Lucide.drawable.lucide_ic_pencil), stringResource(R.string.action_edit), onEdit)
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_repeat),
                stringResource(R.string.bookmark_loop_from_here),
                onLoopFrom,
            )
        }
        ActionGroup {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_trash_2),
                stringResource(R.string.action_delete),
                onDelete,
                destructive = true,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookmarkDialog(
    title: String,
    confirmLabel: String,
    initial: BookmarkDraft,
    durationMs: Long,
    onConfirm: (BookmarkDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    var label by remember { mutableStateOf(initial.label) }
    var selectedColor by remember { mutableIntStateOf(initial.color) }
    var positionMs by remember { mutableLongStateOf(initial.positionMs) }
    var isZone by remember { mutableStateOf(initial.endMs != null) }
    var endMs by remember {
        mutableLongStateOf(initial.endMs ?: clampToTrack(initial.positionMs + DEFAULT_ZONE_MS, durationMs))
    }
    val limit = durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE

    KitsuDialog(
        onDismiss = onDismiss,
        title = title,
        confirm = DialogAction(
            label = confirmLabel,
            enabled = !isZone || endMs > positionMs,
            onClick = {
                onConfirm(BookmarkDraft(label.trim(), selectedColor, positionMs, endMs.takeIf { isZone }))
            },
        ),
    ) {
        SlidingSegmentedControl(
            options = listOf(stringResource(R.string.bookmark_kind_point), stringResource(R.string.bookmark_kind_zone)),
            icons = listOf(lucide(Lucide.drawable.lucide_ic_map_pin), lucide(Lucide.drawable.lucide_ic_brackets)),
            selectedIndex = if (isZone) 1 else 0,
            onSelect = { isZone = it == 1 },
        )
        Spacer(modifier = Modifier.height(12.dp))
        TimeNudger(
            label = stringResource(if (isZone) R.string.bookmark_from else R.string.bookmark_at),
            positionMs = positionMs,
            onChange = { positionMs = it.coerceIn(0L, limit) },
        )
        if (isZone) {
            Spacer(modifier = Modifier.height(8.dp))
            TimeNudger(
                label = stringResource(R.string.bookmark_to),
                positionMs = endMs,
                onChange = { endMs = it.coerceIn(0L, limit) },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        KitsuTextField(
            value = label,
            onValueChange = { label = it },
            label = stringResource(R.string.bookmark_title),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.common_color),
            style = MaterialTheme.typography.labelMedium,
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BOOKMARK_COLORS.forEach { color ->
                val name = stringResource(color.name)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(color.argb))
                        .selectable(selected = color.argb == selectedColor, role = Role.RadioButton) {
                            selectedColor = color.argb
                        }
                        .semantics { contentDescription = name }
                        .then(
                            if (color.argb == selectedColor) {
                                Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

@Composable
fun TimeNudger(
    label: String,
    positionMs: Long,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
    stepMs: Long = NUDGE_MS,
) {
    val seconds = (stepMs / MILLIS_PER_SECOND).toInt()
    val tenths = (stepMs % MILLIS_PER_SECOND / TENTH_MS).toInt()
    val step = if (tenths == 0) "$seconds" else "$seconds.$tenths"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onChange((positionMs - stepMs).coerceAtLeast(0L)) }) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_minus),
                contentDescription = stringResource(R.string.bookmark_nudge_back, step),
            )
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = positionMs.formatDuration(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        IconButton(onClick = { onChange(positionMs + stepMs) }) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_plus),
                contentDescription = stringResource(R.string.bookmark_nudge_forward, step),
            )
        }
    }
}

private fun clampToTrack(positionMs: Long, durationMs: Long): Long =
    if (durationMs > 0) positionMs.coerceAtMost(durationMs) else positionMs

private const val NUDGE_MS = 5_000L
private const val DEFAULT_ZONE_MS = 15_000L
private const val MILLIS_PER_SECOND = 1_000L
private const val TENTH_MS = 100L
private const val ACTIVE_ALPHA = 0.14f
private const val DOT_TILE_ALPHA = 0.18f
