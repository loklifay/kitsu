package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp

/** [positionMs] is read only while drawing and in semantics, so ticks never recompose. */
@Composable
fun MiniSeekBar(
    positionMs: () -> Long,
    durationMs: Long,
    onSeek: (positionMs: Long) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
) {
    // While dragging, preview the dragged position; otherwise follow real playback progress.
    var dragFraction by remember { mutableFloatStateOf(-1f) }
    // Read through state so a duration settling after a skip does not restart the gestures mid-way.
    val duration by rememberUpdatedState(durationMs)
    val seek by rememberUpdatedState(onSeek)
    fun progress(): Float = if (duration > 0) (positionMs().toFloat() / duration).coerceIn(0f, 1f) else 0f
    fun seekTo(fraction: Float) {
        if (duration > 0) seek((fraction.coerceIn(0f, 1f) * duration).toLong())
    }

    Box(
        modifier = modifier
            .height(TOUCH_HEIGHT)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(progress(), 0f..1f)
                setProgress { fraction ->
                    seekTo(fraction)
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0) seekTo(offset.x / size.width)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (size.width > 0) dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        if (size.width > 0) dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        if (dragFraction >= 0f) seekTo(dragFraction)
                        dragFraction = -1f
                    },
                    onDragCancel = { dragFraction = -1f },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val fraction = (if (dragFraction >= 0f) dragFraction else progress()).coerceIn(0f, 1f)
            val barHeight = 3.dp.toPx()
            val corner = CornerRadius(2.dp.toPx())
            val topLeft = Offset(0f, (size.height - barHeight) / 2f)
            drawRoundRect(
                color = activeColor.copy(alpha = TRACK_ALPHA),
                topLeft = topLeft,
                size = Size(size.width, barHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = activeColor,
                topLeft = topLeft,
                size = Size(size.width * fraction, barHeight),
                cornerRadius = corner,
            )
            val thumbRadius = 5.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                // Centred on the fill's end, kept whole at either edge.
                center = Offset(
                    (size.width * fraction).coerceIn(thumbRadius, size.width - thumbRadius),
                    size.height / 2f,
                ),
            )
        }
    }
}

private val TOUCH_HEIGHT = 24.dp
private const val TRACK_ALPHA = 0.25f
