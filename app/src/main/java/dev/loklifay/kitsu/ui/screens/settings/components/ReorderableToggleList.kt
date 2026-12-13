package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/** A list of eye-switched, drag-reordered rows; [onOrderChange] reports the whole order on lift. */
@Composable
fun ReorderableToggleList(
    rows: List<ToggleRow>,
    onOrderChange: (List<String>) -> Unit,
    onToggleVisible: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val orderState = remember(rows) { mutableStateOf(rows.map { it.id }) }
    val workingOrder by orderState
    // A running gesture keeps the lambda it started with, so it reads the current values through these.
    val liveOrderState by rememberUpdatedState(orderState)
    val liveRows by rememberUpdatedState(rows)
    val liveOnOrderChange by rememberUpdatedState(onOrderChange)
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    // The drag converts pixels into row steps, so the row height is measured.
    var rowHeightPx by remember { mutableIntStateOf(0) }

    val rowsById = rows.associateBy { it.id }

    Column(modifier = modifier) {
        workingOrder.forEach { id ->
            val row = rowsById[id] ?: return@forEach
            key(id) {
                val isDragging = draggingId == id

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isDragging) Modifier.zIndex(1f).liftedForDrag(dragOffsetY) else Modifier)
                        .onSizeChanged { if (it.height > 0) rowHeightPx = it.height }
                        .settingsSearchTarget(row.label)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (row.icon != null) {
                        Icon(
                            imageVector = row.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                    }

                    Text(
                        text = row.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (row.visible) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_ALPHA)
                        },
                        modifier = Modifier.weight(1f),
                    )

                    IconButton(onClick = { onToggleVisible(id) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = when {
                                row.locked -> lucide(Lucide.drawable.lucide_ic_lock)
                                row.visible -> lucide(Lucide.drawable.lucide_ic_eye)
                                else -> lucide(Lucide.drawable.lucide_ic_eye_off)
                            },
                            contentDescription = stringResource(
                                when {
                                    row.locked -> R.string.toggle_row_locked
                                    row.visible -> R.string.action_hide
                                    else -> R.string.action_show
                                },
                            ),
                            tint = if (row.visible) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = HANDLE_OFF_ALPHA)
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    if (row.visible) {
                        Spacer(modifier = Modifier.width(4.dp))
                        val liveRowHeight by rememberUpdatedState(rowHeightPx)
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_grip_vertical),
                            contentDescription = stringResource(R.string.action_reorder),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(24.dp)
                                .pointerInput(Unit) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingId = id
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, offset ->
                                            change.consume()
                                            dragOffsetY += offset.y
                                            val height = liveRowHeight.toFloat()
                                            if (height <= 0f) return@detectDragGesturesAfterLongPress
                                            val steps = (dragOffsetY / height).toInt()
                                            if (steps == 0) return@detectDragGesturesAfterLongPress
                                            val moved = liveOrderState.value.moved(id, steps)
                                                ?: return@detectDragGesturesAfterLongPress
                                            liveOrderState.value = moved
                                            dragOffsetY -= steps * height
                                        },
                                        onDragEnd = {
                                            liveOnOrderChange(liveOrderState.value)
                                            draggingId = null
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            liveOrderState.value = liveRows.map { it.id }
                                            draggingId = null
                                            dragOffsetY = 0f
                                        },
                                    )
                                },
                        )
                    }
                }
            }
        }
    }
}

/**
 * One row: what it says, what it shows, and whether it is currently switched on. A [locked] row is
 * always on: its eye becomes a lock, and a tap on it still reaches `onToggleVisible` to explain why.
 */
data class ToggleRow(
    val id: String,
    val label: String,
    val visible: Boolean,
    val icon: ImageVector? = null,
    val locked: Boolean = false,
)

/** The stored ids still [known]; the stored order may name ids that no longer exist. */
fun knownIdOrder(stored: List<String>, known: List<String>): List<String> = stored.filter { it in known }.distinct()

/** The order with [id] moved [steps] rows, or null when that would not move it anywhere. */
private fun List<String>.moved(id: String, steps: Int): List<String>? {
    val from = indexOf(id).takeIf { it >= 0 } ?: return null
    val to = (from + steps).coerceIn(0, lastIndex)
    if (from == to) return null
    return toMutableList().apply {
        removeAt(from)
        add(to, id)
    }
}

/** Lifts the dragged row off the list. */
private fun Modifier.liftedForDrag(offsetY: Float): Modifier = this
    .offset { IntOffset(0, offsetY.toInt()) }
    .graphicsLayer {
        shadowElevation = DRAG_ELEVATION
        scaleX = DRAG_SCALE
        scaleY = DRAG_SCALE
        alpha = DRAG_ALPHA
        shape = RoundedCornerShape(KitsuRadius.M)
        clip = false
    }

private const val DISABLED_ALPHA = 0.5f
private const val HANDLE_OFF_ALPHA = 0.4f
private const val DRAG_ELEVATION = 8f
private const val DRAG_SCALE = 1.03f
private const val DRAG_ALPHA = 0.85f
