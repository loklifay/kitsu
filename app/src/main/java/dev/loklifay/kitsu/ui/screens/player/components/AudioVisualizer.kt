package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.domain.service.VisualizerService
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.flow.StateFlow

/** Read in the draw phase only, so a frame never recomposes. Smoothing applies only on the way down. */
@Composable
fun AudioVisualizer(
    fftData: StateFlow<FloatArray>,
    waveformData: () -> FloatArray,
    style: VisualizerStyle,
    accentColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 80.dp,
    sensitivity: Int = 70,
    smoothness: Int = 70,
) {
    if (style == VisualizerStyle.OFF) return

    val levels = rememberSmoothedLevels(fftData, sensitivity, smoothness)
    val paths = remember { VisualizerPaths() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        when (style) {
            VisualizerStyle.BARS -> drawBars(levels.value, accentColor)
            VisualizerStyle.WAVE -> drawWave(waveformData(), accentColor, paths)
            VisualizerStyle.CIRCULAR -> drawCircular(levels.value, accentColor)
            VisualizerStyle.MIRRORED -> drawMirrored(levels.value, accentColor)
            VisualizerStyle.BLOB -> drawBlob(levels.value, accentColor, paths)
            VisualizerStyle.OFF -> Unit
        }
    }
}

@Composable
fun MiniVisualizer(
    fftData: StateFlow<FloatArray>,
    accentColor: Color,
    modifier: Modifier = Modifier,
    sensitivity: Int = 70,
) {
    val smoothed = rememberSmoothedLevels(fftData, sensitivity, MINI_SMOOTHNESS)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp),
    ) {
        val levels = smoothed.value
        val barCount = min(levels.size, MINI_BAR_COUNT)
        if (barCount == 0) return@Canvas
        val barWidth = size.width / (barCount * 2f)
        val gap = barWidth

        for (i in 0 until barCount) {
            val barHeight = levels[i] * size.height
            val x = i * (barWidth + gap) + gap / 2
            drawRoundRect(
                color = accentColor.copy(alpha = 0.6f + levels[i] * 0.4f),
                topLeft = Offset(x, size.height - barHeight),
                size = Size(barWidth, barHeight.coerceAtLeast(2f)),
                cornerRadius = CornerRadius(barWidth / 2),
            )
        }
    }
}

/** The decay tail advances state, so it runs from a collector: a replayed `remember` would decay twice. */
@Composable
private fun rememberSmoothedLevels(
    fftData: StateFlow<FloatArray>,
    sensitivity: Int,
    smoothness: Int,
): State<FloatArray> {
    val levels = remember { mutableStateOf(FloatArray(0)) }
    LaunchedEffect(fftData, sensitivity, smoothness) {
        fftData.collect { levels.value = smoothLevels(levels.value, it, sensitivity, smoothness, FRAME_STEP_SHARE) }
    }
    return levels
}

private class VisualizerPaths {
    val line = Path()
    val fill = Path()
}

/** The meter follows the attack instantly and falls at a rate set by [smoothness]. */
internal fun smoothLevels(
    previous: FloatArray,
    fftData: FloatArray,
    sensitivity: Int,
    smoothness: Int,
    stepShare: Float = 1f,
): FloatArray {
    val gain = sensitivity / SENSITIVITY_UNITY
    val fall = 1f - (smoothness.coerceIn(0, MAX_SMOOTHNESS) / SMOOTHNESS_SCALE).pow(stepShare)
    return FloatArray(fftData.size) { band ->
        val target = (fftData[band] * gain).coerceIn(0f, 1f)
        val last = previous.getOrElse(band) { 0f }
        if (target >= last) target else last + (target - last) * fall
    }
}

private const val SENSITIVITY_UNITY = 50f
private const val SMOOTHNESS_SCALE = 100f
private const val MAX_SMOOTHNESS = 95
private const val MINI_SMOOTHNESS = 60
private const val MINI_BAR_COUNT = 16

/** Smoothness is defined per tenth of a second, the platform Visualizer's rate; a faster frame takes its share. */
private const val SMOOTHNESS_STEP_MS = 100f
private const val FRAME_STEP_SHARE = VisualizerService.FRAME_INTERVAL_MS / SMOOTHNESS_STEP_MS

@Suppress("MagicNumber") // drawing proportions of the visualiser shape, tuned by eye
private fun DrawScope.drawBars(data: FloatArray, color: Color) {
    val barCount = data.size
    val barWidth = size.width / (barCount * 1.5f)
    val gap = barWidth * 0.5f

    for (i in 0 until barCount) {
        val barHeight = data[i] * size.height * 0.9f
        val x = i * (barWidth + gap) + gap
        val alpha = 0.4f + data[i] * 0.6f

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    color.copy(alpha = alpha),
                    color.copy(alpha = alpha * 0.5f),
                ),
                startY = size.height - barHeight,
                endY = size.height,
            ),
            topLeft = Offset(x, size.height - barHeight),
            size = Size(barWidth, barHeight.coerceAtLeast(2f)),
            cornerRadius = CornerRadius(barWidth / 2),
        )
    }
}

@Suppress("MagicNumber") // drawing proportions of the visualiser shape, tuned by eye
private fun DrawScope.drawWave(data: FloatArray, color: Color, paths: VisualizerPaths) {
    if (data.size < 2) return

    val path = paths.line.apply { rewind() }
    val pointCount = data.size
    val segmentWidth = size.width / (pointCount - 1)
    val centerY = size.height / 2

    path.moveTo(0f, centerY + data[0] * centerY * 0.8f)

    for (i in 1 until pointCount) {
        val x = i * segmentWidth
        val y = centerY + data[i] * centerY * 0.8f

        val prevX = (i - 1) * segmentWidth
        val prevY = centerY + data[i - 1] * centerY * 0.8f

        val cx1 = prevX + segmentWidth / 2
        val cx2 = x - segmentWidth / 2

        path.cubicTo(cx1, prevY, cx2, y, x, y)
    }

    drawPath(
        path = path,
        color = color.copy(alpha = 0.8f),
        style = Stroke(width = 3f, cap = StrokeCap.Round),
    )

    val fillPath = paths.fill.apply {
        rewind()
        addPath(path)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                color.copy(alpha = 0.3f),
                color.copy(alpha = 0.05f),
            ),
        ),
    )
}

@Suppress("MagicNumber") // drawing proportions of the visualiser shape, tuned by eye
private fun DrawScope.drawCircular(data: FloatArray, color: Color) {
    val centerX = size.width / 2
    val centerY = size.height / 2
    val baseRadius = min(centerX, centerY) * 0.4f
    val maxBarLength = min(centerX, centerY) * 0.5f
    val barCount = data.size

    for (i in 0 until barCount) {
        val angle = (i.toFloat() / barCount) * 2 * PI.toFloat()
        val barLength = data[i] * maxBarLength

        val startX = centerX + cos(angle) * baseRadius
        val startY = centerY + sin(angle) * baseRadius
        val endX = centerX + cos(angle) * (baseRadius + barLength)
        val endY = centerY + sin(angle) * (baseRadius + barLength)

        drawLine(
            color = color.copy(alpha = 0.5f + data[i] * 0.5f),
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = 3f,
            cap = StrokeCap.Round,
        )
    }

    drawCircle(
        color = color.copy(alpha = 0.2f),
        radius = baseRadius,
        center = Offset(centerX, centerY),
    )
}

@Suppress("MagicNumber") // drawing proportions of the visualiser shape, tuned by eye
private fun DrawScope.drawMirrored(data: FloatArray, color: Color) {
    val barCount = data.size
    val barWidth = size.width / (barCount * 1.5f)
    val gap = barWidth * 0.5f
    val centerY = size.height / 2

    for (i in 0 until barCount) {
        val barHeight = data[i] * centerY * 0.85f
        val x = i * (barWidth + gap) + gap
        val alpha = 0.4f + data[i] * 0.6f

        drawRoundRect(
            color = color.copy(alpha = alpha),
            topLeft = Offset(x, centerY - barHeight),
            size = Size(barWidth, barHeight.coerceAtLeast(1f)),
            cornerRadius = CornerRadius(barWidth / 2),
        )

        drawRoundRect(
            color = color.copy(alpha = alpha * 0.7f),
            topLeft = Offset(x, centerY),
            size = Size(barWidth, barHeight.coerceAtLeast(1f)),
            cornerRadius = CornerRadius(barWidth / 2),
        )
    }
}

@Suppress("MagicNumber") // drawing proportions of the visualiser shape, tuned by eye
private fun DrawScope.drawBlob(data: FloatArray, color: Color, paths: VisualizerPaths) {
    if (data.isEmpty()) return
    val centerX = size.width / 2
    val centerY = size.height / 2
    val baseRadius = min(centerX, centerY) * 0.5f
    val pointCount = data.size.coerceAtMost(64)

    val path = paths.line.apply { rewind() }

    for (i in 0 until pointCount) {
        val angle = (i.toFloat() / pointCount) * 2 * PI.toFloat()
        val displacement = data[i % data.size] * baseRadius * 0.4f
        val radius = baseRadius + displacement

        val x = centerX + cos(angle) * radius
        val y = centerY + sin(angle) * radius

        if (i == 0) {
            path.moveTo(x, y)
        } else {
            val prevAngle = ((i - 1).toFloat() / pointCount) * 2 * PI.toFloat()
            val prevDisplacement = data[(i - 1) % data.size] * baseRadius * 0.4f
            val prevRadius = baseRadius + prevDisplacement

            val prevX = centerX + cos(prevAngle) * prevRadius
            val prevY = centerY + sin(prevAngle) * prevRadius

            val midAngle = (prevAngle + angle) / 2
            val midRadius = (prevRadius + radius) / 2
            val cx = centerX + cos(midAngle) * midRadius * 1.1f
            val cy = centerY + sin(midAngle) * midRadius * 1.1f

            path.quadraticTo(cx, cy, x, y)
        }
    }
    path.close()

    drawPath(
        path = path,
        brush = Brush.radialGradient(
            colors = listOf(
                color.copy(alpha = 0.4f),
                color.copy(alpha = 0.1f),
            ),
            center = Offset(centerX, centerY),
            radius = baseRadius * 1.5f,
        ),
    )
    drawPath(
        path = path,
        color = color.copy(alpha = 0.6f),
        style = Stroke(width = 2f),
    )
}
