package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** The whole track is [brush] (a hue wheel, a saturation ramp) and the thumb is filled by [thumbColor]. */
@Composable
fun GradientSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    brush: Brush,
    thumbColor: Color,
    label: String,
    modifier: Modifier = Modifier,
) {
    val span = valueRange.endInclusive - valueRange.start
    val currentOnChange by rememberUpdatedState(onValueChange)
    // The thumb stays inside the track, so a touch maps over the span its centre travels.
    val fromX = { x: Float, width: Float, radius: Float ->
        valueRange.start + ((x - radius) / (width - radius * 2)).coerceIn(0f, 1f) * span
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange)
                setProgress { target ->
                    currentOnChange(target.coerceIn(valueRange.start, valueRange.endInclusive))
                    true
                }
            }
            .pointerInput(valueRange) {
                detectTapGestures { currentOnChange(fromX(it.x, size.width.toFloat(), thumbRadius(size.height))) }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    currentOnChange(fromX(change.position.x, size.width.toFloat(), thumbRadius(size.height)))
                }
            },
    ) {
        val trackHeight = 14.dp.toPx()
        val radius = thumbRadius(size.height.toInt())
        drawRoundRect(
            brush = brush,
            topLeft = Offset(0f, (size.height - trackHeight) / 2),
            size = Size(size.width, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2),
        )
        val fraction = if (span > 0f) (value - valueRange.start) / span else 0f
        val centre = Offset(radius + fraction.coerceIn(0f, 1f) * (size.width - radius * 2), size.height / 2)
        drawCircle(Color.Black.copy(alpha = 0.25f), radius + 1.dp.toPx(), centre)
        drawCircle(thumbColor, radius, centre)
        drawCircle(Color.White, radius, centre, style = Stroke(width = 3.dp.toPx()))
    }
}

private fun Density.thumbRadius(height: Int): Float = height / 2f - THUMB_INSET.toPx()

private val THUMB_INSET = 2.dp
