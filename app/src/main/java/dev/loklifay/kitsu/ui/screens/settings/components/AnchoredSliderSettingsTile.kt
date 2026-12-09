package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.NumberWheelDialog
import dev.loklifay.kitsu.ui.components.common.ValueSlider
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the slider's thumb centre stops short of either end of its track. */
private val THUMB_TRAVEL_INSET = 10.dp

/**
 * A numeric setting in [range]: the slider snaps to named anchors within [snapDistance], and the value opens
 * a wheel for an exact number whose [wheelRange] may exceed the slider's. [preview] follows the thumb.
 */
@Composable
fun AnchoredSliderSettingsTile(
    title: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    anchors: List<SliderAnchor> = emptyList(),
    icon: ImageVector? = null,
    step: Int = 1,
    snapDistance: Int = step,
    unitLabel: String? = null,
    wheelRange: IntRange = range,
    exactOnDoubleTap: Boolean = false,
    valueFormat: ((Int) -> String)? = null,
    preview: (@Composable (value: Int) -> Unit)? = null,
) {
    var sliderValue by remember { mutableFloatStateOf(value.coerceIn(range).toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var showWheel by remember { mutableStateOf(false) }
    val anchorValues = anchors.map { it.value }
    // A value set from outside the thumb (an anchor, the wheel) glides there; a drag cancels the glide.
    LaunchedEffect(value, dragging) {
        if (dragging) return@LaunchedEffect
        animate(
            initialValue = sliderValue,
            targetValue = value.coerceIn(range).toFloat(),
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        ) { current, _ -> sliderValue = current }
    }
    val shown = if (dragging) snapToAnchor(sliderValue, range, step, anchorValues, snapDistance) else value
    // A value typed past the slider's end stands as typed until the thumb is moved.
    val previewValue = if (!dragging && value !in range) value else sliderValue.roundToInt()
    val valueText = when {
        valueFormat != null -> valueFormat(shown)
        unitLabel == null -> "$shown"
        else -> "$shown $unitLabel"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .settingsSearchTarget(title)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(16.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            ExactValue(text = valueText, onDoubleTapOnly = exactOnDoubleTap, onOpen = { showWheel = true })
        }

        ValueSlider(
            value = sliderValue,
            onValueChange = {
                sliderValue = it
                dragging = true
            },
            onValueChangeFinished = {
                dragging = false
                onValueChange(snapToAnchor(sliderValue, range, step, anchorValues, snapDistance))
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.padding(top = 4.dp),
        )

        if (anchors.isNotEmpty()) {
            AnchorLabels(anchors = anchors, range = range, current = shown, onPick = onValueChange)
        }

        // Below the track, so a preview that grows with the value never moves the thumb under the finger.
        if (preview != null) {
            Spacer(modifier = Modifier.size(12.dp))
            preview(previewValue)
        }
    }

    if (showWheel) {
        NumberWheelDialog(
            title = title,
            values = wheelRange.toList(),
            initialValue = value.coerceIn(wheelRange),
            confirmText = stringResource(R.string.action_save),
            onConfirm = {
                onValueChange(it)
                showWheel = false
            },
            onDismiss = { showWheel = false },
            unitLabel = unitLabel,
            format = valueFormat ?: Int::toString,
            presets = anchorValues,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExactValue(text: String, onDoubleTapOnly: Boolean, onOpen: () -> Unit) {
    val label = stringResource(R.string.settings_enter_exact_value)
    val gesture = if (onDoubleTapOnly) {
        // Long press as well: TalkBack has no double tap of its own to give.
        Modifier.combinedClickable(
            onClick = {},
            onDoubleClick = onOpen,
            onLongClick = onOpen,
            onLongClickLabel = label,
            role = Role.Button,
        )
    } else {
        Modifier.clickable(onClickLabel = label, role = Role.Button, onClick = onOpen)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(KitsuRadius.S))
            .then(gesture)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** Each anchor's name sits under the point of the track it stands for; tapping it jumps there. */
@Composable
private fun AnchorLabels(anchors: List<SliderAnchor>, range: IntRange, current: Int, onPick: (Int) -> Unit) {
    Layout(
        content = {
            anchors.forEach { anchor ->
                val active = anchor.value == current
                val color by animateColorAsState(
                    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "anchor_label",
                )
                Text(
                    text = anchor.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = color,
                    modifier = Modifier
                        .clip(RoundedCornerShape(KitsuRadius.S))
                        .clickable(role = Role.Button) { onPick(anchor.value) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
        val width = constraints.maxWidth
        val inset = THUMB_TRAVEL_INSET.roundToPx()
        val span = (range.last - range.first).coerceAtLeast(1)
        layout(width, placeables.maxOfOrNull { it.height } ?: 0) {
            placeables.forEachIndexed { index, placeable ->
                val fraction = (anchors[index].value - range.first).toFloat() / span
                val centre = inset + fraction * (width - inset * 2)
                val x = (centre - placeable.width / 2f).roundToInt().coerceIn(0, width - placeable.width)
                placeable.place(x, 0)
            }
        }
    }
}

/** The value a slider at [raw] settles on: the nearest anchor within [snapDistance], else the nearest [step]. */
internal fun snapToAnchor(raw: Float, range: IntRange, step: Int, anchors: List<Int>, snapDistance: Int): Int {
    val nearestAnchor = anchors.minByOrNull { abs(it - raw) }
    if (nearestAnchor != null && abs(nearestAnchor - raw) <= snapDistance) return nearestAnchor
    val stepped = range.first + ((raw - range.first) / step).roundToInt() * step
    return stepped.coerceIn(range)
}
