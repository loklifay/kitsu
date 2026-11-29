package dev.loklifay.kitsu.ui.components.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.theme.currentMotion
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val STEP = 14.dp
private val RULER_HEIGHT = 56.dp

private const val FLING_CARRY = 0.18f

/** Always settles on a whole value in [range]; [onValueChange] fires then. */
@Composable
fun RulerPicker(
    range: IntRange,
    value: Int,
    onValueChange: (Int) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    majorEvery: Int = 5,
    valueText: (Int) -> String = Int::toString,
    onTick: () -> Unit = {},
    onRoll: (Int) -> Unit = {},
) {
    val position = remember { Animatable(value.coerceIn(range).toFloat()) }
    val motion = currentMotion()
    var dragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { STEP.toPx() }
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnTick by rememberUpdatedState(onTick)
    val currentOnRoll by rememberUpdatedState(onRoll)
    val low = range.first.toFloat()
    val high = range.last.toFloat()

    LaunchedEffect(value) {
        if (!dragging && position.value.roundToInt() != value) {
            position.animateTo(
                value.coerceIn(range).toFloat(),
                motion.spec(spring(stiffness = Spring.StiffnessMediumLow), minimal = snap()),
            )
        }
    }
    // Every whole value the tape passes under the mark, whoever moves it.
    LaunchedEffect(Unit) {
        var last = position.value.roundToInt()
        snapshotFlow { position.value.roundToInt() }.collect { now ->
            if (now != last) {
                last = now
                currentOnTick()
                currentOnRoll(now)
            }
        }
    }

    val settleAt: (Float) -> Unit = { target ->
        val snapped = target.roundToInt().coerceIn(range)
        scope.launch {
            position.animateTo(
                snapped.toFloat(),
                motion.spec(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow), minimal = snap()),
            )
        }
        currentOnChange(snapped)
    }

    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    val markColor = MaterialTheme.colorScheme.primary
    val shown = position.value.roundToInt()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(RULER_HEIGHT)
            .semantics {
                contentDescription = label
                stateDescription = valueText(shown)
                progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat(), low..high, range.last - range.first - 1)
                setProgress { target ->
                    settleAt(target)
                    true
                }
            }
            .pointerInput(range) {
                detectTapGestures { offset ->
                    val step = if (offset.x < size.width / 2) -1 else 1
                    settleAt(position.value.roundToInt() + step.toFloat())
                }
            }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    scope.launch { position.snapTo((position.value - delta / stepPx).coerceIn(low, high)) }
                },
                onDragStarted = { dragging = true },
                onDragStopped = { velocity ->
                    dragging = false
                    settleAt(position.value - velocity / stepPx * FLING_CARRY)
                },
            ),
    ) {
        val centre = size.width / 2
        val visible = (centre / stepPx).toInt() + 1
        val current = position.value
        for (tick in (current.toInt() - visible)..(current.toInt() + visible + 1)) {
            if (tick !in range) continue
            val x = centre + (tick - current) * stepPx
            val fade = (1f - abs(x - centre) / centre).coerceIn(0f, 1f)
            val major = tick % majorEvery == 0
            drawTick(x, major, tickColor.copy(alpha = fade * if (major) 0.9f else 0.45f))
            if (major) {
                val faded = labelStyle.copy(color = labelStyle.color.copy(alpha = fade))
                val text = textMeasurer.measure(valueText(tick), faded)
                drawText(text, topLeft = Offset(x - text.size.width / 2f, size.height - text.size.height))
            }
        }
        val markWidth = 3.dp.toPx()
        drawRoundRect(
            color = markColor,
            topLeft = Offset(centre - markWidth / 2, 0f),
            size = Size(markWidth, size.height * MARK_SHARE),
            cornerRadius = CornerRadius(markWidth / 2),
        )
    }
}

private fun DrawScope.drawTick(x: Float, major: Boolean, color: Color) {
    val width = 2.dp.toPx()
    val height = size.height * if (major) MAJOR_SHARE else MINOR_SHARE
    drawRoundRect(
        color = color,
        topLeft = Offset(x - width / 2, (size.height * MARK_SHARE - height) / 2),
        size = Size(width, height),
        cornerRadius = CornerRadius(width / 2),
    )
}

private const val MARK_SHARE = 0.62f
private const val MAJOR_SHARE = 0.5f
private const val MINOR_SHARE = 0.26f
