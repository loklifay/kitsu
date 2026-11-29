package dev.loklifay.kitsu.ui.screens.queue

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.dao.QueueSummary
import dev.loklifay.kitsu.domain.model.CollectionIcon
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.CollectionIconGrid
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.lucide

/** The pill is custom because `FilterChip` owns its click and cannot take a long press. */
@Composable
fun QueueSwitcher(
    queues: List<QueueSummary>,
    activeQueueId: Long,
    onSelect: (Long) -> Unit,
    onCreate: () -> Unit,
    onEdit: (QueueSummary) -> Unit,
    onDelete: (QueueSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PILL_GAP),
        contentPadding = PaddingValues(horizontal = ROW_PADDING, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(queues, key = { _, queue -> queue.id }) { index, queue ->
            QueuePill(
                label = queueLabel(queue, index),
                icon = CollectionIcon.of(queue.icon),
                trackCount = queue.trackCount,
                selected = queue.id == activeQueueId,
                onSelect = { onSelect(queue.id) },
                onEdit = { onEdit(queue) },
                onDelete = { onDelete(queue) },
            )
        }
        item(key = "new") {
            val description = stringResource(R.string.queue_new)
            Surface(
                onClick = onCreate,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(PILL_HEIGHT)
                    .semantics { contentDescription = description },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_plus),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueuePill(
    label: String,
    icon: CollectionIcon,
    trackCount: Int,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val editLabel = stringResource(R.string.queue_edit)
    val deleteLabel = stringResource(R.string.queue_delete)
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        label = "queue_pill",
    )
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        label = "queue_pill_content",
    )

    Row(
        modifier = Modifier
            .height(PILL_HEIGHT)
            .clip(CircleShape)
            .background(container)
            .combinedClickable(onClick = onSelect, onLongClick = onEdit)
            // A screen reader cannot discover a long press.
            .semantics {
                role = Role.Tab
                this.selected = selected
                customActions = listOf(
                    CustomAccessibilityAction(editLabel) {
                        onEdit()
                        true
                    },
                    CustomAccessibilityAction(deleteLabel) {
                        onDelete()
                        true
                    },
                )
            }
            .padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(lucide(icon.drawable), contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = trackCount.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = content.copy(alpha = COUNT_ALPHA),
        )
    }
}

/** The name field shows the queue's numbered name when blank. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueEditorSheet(
    queue: QueueSummary,
    defaultLabel: String,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String) -> Unit,
    onDelete: () -> Unit,
) {
    var name by rememberSaveable(queue.id) { mutableStateOf(queue.name) }
    var icon by rememberSaveable(queue.id) { mutableStateOf(CollectionIcon.of(queue.icon)) }

    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = lucide(icon.drawable),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = name.ifBlank { defaultLabel },
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            KitsuTextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.queue_rename_title),
                placeholder = defaultLabel,
                modifier = Modifier.fillMaxWidth(),
            )

            GroupLabel(stringResource(R.string.collection_icon))
            CollectionIconGrid(selected = icon, onSelect = { icon = it })

            DialogActionRow(
                confirm = DialogAction(stringResource(R.string.action_save)) { onSave(name, icon.key) },
                dismiss = DialogAction(stringResource(R.string.action_cancel), onClick = onDismiss),
            )

            // Apart from the save/cancel pair: deleting is not the alternative to saving.
            ActionGroup {
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_trash_2),
                    stringResource(R.string.queue_delete),
                    onClick = onDelete,
                    destructive = true,
                )
            }
        }
    }
}

@Composable
fun queueLabel(queue: QueueSummary, index: Int): String =
    queue.name.ifBlank { stringResource(R.string.queue_default_name, index + 1) }

private val PILL_GAP = 8.dp
private val ROW_PADDING = 16.dp
private val PILL_HEIGHT = 40.dp
private const val COUNT_ALPHA = 0.7f
