package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.util.formatDuration
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private const val WAVE_CYCLES = 8f

/** Amplitude floor so quiet passages still read as a wave. */
private const val WAVE_MIN_AMPLITUDE = 0.22f

private const val MAX_WAVE_POINTS = 400

private const val WAVE_CYCLE_MS = 2000

private const val DENSITY_MAX = 100
private const val TOP_BAR_HEIGHT_FRACTION = 0.92f
private const val ENVELOPE_MAX_HALF = 0.45f
private const val ENVELOPE_MIN_HALF = 0.04f

private val BOOKMARK_SNAP = 12.dp
private const val SEEK_THUMB_SCALE = 1.6f
private const val THUMB_GROW_MS = 120

internal fun bookmarkNear(
    bookmarks: List<AudioBookmarkEntity>,
    x: Float,
    width: Float,
    durationMs: Long,
    snapPx: Float,
): AudioBookmarkEntity? {
    if (durationMs <= 0 || width <= 0f) return null
    return bookmarks
        .map { it to abs(it.positionMs.toFloat() / durationMs * width - x) }
        .filter { (_, distance) -> distance <= snapPx }
        .minByOrNull { (_, distance) -> distance }
        ?.first
}

/** [style] is one of "line", "wave", "sound", "dots"; [bufferedFraction] is drawn behind the played part. */
@Composable
fun PlayerProgressBar(
    positionMs: Long,
    durationMs: Long,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    style: String = "line",
    gradientStart: Color? = null,
    gradientEnd: Color? = null,
    bookmarks: List<AudioBookmarkEntity> = emptyList(),
    soundBarDensity: Int = 50,
    waveformShape: String = "bars",
    dotsDensity: Int = 50,
    waveformData: FloatArray? = null,
    isPlaying: Boolean = true,
    onLongPress: ((Long) -> Unit)? = null,
    bufferedFraction: Float = 0f,
    showRemaining: Boolean = false,
    onToggleRemaining: (() -> Unit)? = null,
) {
    var isSeeking by remember { mutableStateOf(false) }
    var seekProgress by remember { mutableFloatStateOf(0f) }

    val progress = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
    val displayProgress = if (isSeeking) seekProgress else progress

    // The gesture detectors are keyed on nothing and read these: the exact duration arrives just after a track
    // change, and a restart would drop a tap or drag in progress.
    val currentDurationMs by rememberUpdatedState(durationMs)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentBookmarks by rememberUpdatedState(bookmarks)

    val motion = currentMotion()
    val thumbScale by animateFloatAsState(
        targetValue = if (isSeeking) SEEK_THUMB_SCALE else 1f,
        animationSpec = motion.spec(tween(THUMB_GROW_MS)),
        label = "seek_thumb",
    )
    val bubbleMeasurer = rememberTextMeasurer()
    val bubbleStyle = MaterialTheme.typography.labelMedium.copy(color = Color.Black)

    val inactiveColor = Color.White.copy(alpha = 0.2f)
    val bufferedColor = Color.White.copy(alpha = 0.35f)
    val barHeight = when (style) {
        "sound" -> 48.dp
        "wave" -> 32.dp
        "dots" -> 20.dp
        else -> 20.dp // line
    }

    // Wave phase: an Animatable, read by the Canvas in the draw phase so it does not recompose.
    val wavePhase = remember { Animatable(0f) }
    LaunchedEffect(style, isPlaying, motion) {
        if (style != "wave" || !isPlaying || !motion.decorates) return@LaunchedEffect
        val cycle = 2f * PI.toFloat()
        while (true) {
            wavePhase.animateTo(
                targetValue = wavePhase.value + cycle,
                animationSpec = tween(durationMillis = WAVE_CYCLE_MS, easing = LinearEasing),
            )
            wavePhase.snapTo(wavePhase.value % cycle)
        }
    }

    val soundBarCache = remember { SoundBarCache() }
    val waveEnvelopeCache = remember { WaveEnvelopeCache() }
    val activeBrush = remember(gradientStart, gradientEnd) {
        if (gradientStart != null && gradientEnd != null) {
            Brush.horizontalGradient(listOf(gradientStart, gradientEnd))
        } else {
            null
        }
    }

    val seekDescription = stringResource(R.string.player_seek_bar)
    val stateText = stringResource(
        R.string.player_seek_state,
        positionMs.formatDuration(),
        durationMs.formatDuration(),
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .semantics {
                    contentDescription = seekDescription
                    stateDescription = stateText
                    if (durationMs > 0) {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = positionMs.coerceIn(0L, durationMs).toFloat(),
                            range = 0f..durationMs.toFloat(),
                        )
                        setProgress { target ->
                            currentOnSeek(target.toLong().coerceIn(0L, currentDurationMs))
                            true
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = { offset ->
                            val longPress = currentOnLongPress
                            if (currentDurationMs > 0 && longPress != null) {
                                val pressProgress = (offset.x / size.width).coerceIn(0f, 1f)
                                longPress((pressProgress * currentDurationMs).toLong())
                            }
                        },
                        onTap = { offset ->
                            if (currentDurationMs > 0) {
                                val snapped = bookmarkNear(
                                    bookmarks = currentBookmarks,
                                    x = offset.x,
                                    width = size.width.toFloat(),
                                    durationMs = currentDurationMs,
                                    snapPx = BOOKMARK_SNAP.toPx(),
                                )
                                val tapProgress = (offset.x / size.width).coerceIn(0f, 1f)
                                currentOnSeek(snapped?.positionMs ?: (tapProgress * currentDurationMs).toLong())
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isSeeking = true
                            seekProgress = (offset.x / size.width).coerceIn(0f, 1f)
                        },
                        // Mapped from the finger position, not accumulated: onDragStart and onHorizontalDrag
                        // both report the first move after the slop.
                        onDragEnd = {
                            isSeeking = false
                            currentOnSeek((seekProgress * currentDurationMs).toLong())
                        },
                        onDragCancel = { isSeeking = false },
                        onHorizontalDrag = { change, _ ->
                            seekProgress = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                    )
                },
        ) {
            if (bufferedFraction > displayProgress && (style == "line" || style == "wave")) {
                drawBuffered(bufferedFraction.coerceAtMost(1f), bufferedColor)
            }
            when (style) {
                "wave" -> drawWaveStyle(
                    progress = displayProgress,
                    activeColor = accentColor,
                    inactiveColor = inactiveColor,
                    phaseOffset = wavePhase.value,
                    activeBrush = activeBrush,
                    waveformData = waveformData,
                    cache = waveEnvelopeCache,
                    thumbScale = thumbScale,
                )

                "sound" -> if (waveformData != null && waveformData.isNotEmpty()) {
                    drawSoundStyle(
                        progress = displayProgress,
                        activeColor = accentColor,
                        inactiveColor = inactiveColor,
                        activeBrush = activeBrush,
                        soundBarDensity = soundBarDensity,
                        shape = waveformShape,
                        waveformData = waveformData,
                        cache = soundBarCache,
                    )
                } else {
                    drawLineStyle(displayProgress, accentColor, inactiveColor, activeBrush, thumbScale)
                }

                "dots" -> drawDotsStyle(displayProgress, accentColor, inactiveColor, activeBrush, dotsDensity)

                else -> drawLineStyle(displayProgress, accentColor, inactiveColor, activeBrush, thumbScale)
            }

            bookmarks.forEach { bookmark ->
                if (durationMs > 0) {
                    val bookmarkX = (bookmark.positionMs.toFloat() / durationMs) * size.width
                    val markerColor = Color(bookmark.color)
                    drawCircle(
                        color = markerColor,
                        radius = 3.dp.toPx(),
                        center = Offset(bookmarkX, 3.dp.toPx()),
                    )
                    if (bookmark.endPositionMs != null) {
                        val endX = (bookmark.endPositionMs.toFloat() / durationMs) * size.width
                        drawRect(
                            color = markerColor.copy(alpha = 0.2f),
                            topLeft = Offset(bookmarkX, 0f),
                            size = Size(endX - bookmarkX, size.height),
                        )
                    }
                }
            }

            if (isSeeking) {
                drawSeekBubble(
                    text = (seekProgress * durationMs).toLong().formatDuration(),
                    fraction = seekProgress,
                    measurer = bubbleMeasurer,
                    style = bubbleStyle,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val displayPositionMs = if (isSeeking) {
                (seekProgress * durationMs).toLong()
            } else {
                positionMs
            }

            Text(
                text = displayPositionMs.formatDuration(),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.clearAndSetSemantics {},
            )
            val remainingLabel = stringResource(R.string.player_show_remaining)
            val totalLabel = stringResource(R.string.player_show_total)
            Text(
                text = if (showRemaining) {
                    MINUS_SIGN + (durationMs - displayPositionMs).coerceAtLeast(0L).formatDuration()
                } else {
                    durationMs.formatDuration()
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
                modifier = if (onToggleRemaining != null) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = if (showRemaining) totalLabel else remainingLabel,
                        onClick = onToggleRemaining,
                    )
                } else {
                    Modifier
                },
            )
        }
    }
}

private const val MINUS_SIGN = "\u2212"

private fun DrawScope.drawBuffered(fraction: Float, color: Color) {
    val trackHeight = 4.dp.toPx()
    val centerY = size.height / 2
    drawRoundRect(
        color = color,
        topLeft = Offset(0f, centerY - trackHeight / 2),
        size = Size(size.width * fraction, trackHeight),
        cornerRadius = CornerRadius(trackHeight / 2),
    )
}

private fun DrawScope.drawSeekBubble(text: String, fraction: Float, measurer: TextMeasurer, style: TextStyle) {
    val layout = measurer.measure(text, style)
    val padH = 8.dp.toPx()
    val padV = 4.dp.toPx()
    val width = layout.size.width + padH * 2
    val height = layout.size.height + padV * 2
    val left = (size.width * fraction - width / 2).coerceIn(0f, (size.width - width).coerceAtLeast(0f))
    val top = -height - 6.dp.toPx()
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(height / 2),
    )
    drawText(layout, topLeft = Offset(left + padH, top + padV))
}

private fun DrawScope.drawLineStyle(
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    activeBrush: Brush? = null,
    thumbScale: Float = 1f,
) {
    val trackHeight = 4.dp.toPx()
    val centerY = size.height / 2
    val thumbRadius = 6.dp.toPx() * thumbScale

    drawRoundRect(
        color = inactiveColor,
        topLeft = Offset(0f, centerY - trackHeight / 2),
        size = Size(size.width, trackHeight),
        cornerRadius = CornerRadius(trackHeight / 2),
    )

    val activeWidth = size.width * progress
    if (activeWidth > 0) {
        if (activeBrush != null) {
            drawRoundRect(
                brush = activeBrush,
                topLeft = Offset(0f, centerY - trackHeight / 2),
                size = Size(activeWidth, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2),
            )
        } else {
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(0f, centerY - trackHeight / 2),
                size = Size(activeWidth, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2),
            )
        }
    }

    drawCircle(
        color = activeColor,
        radius = thumbRadius,
        center = Offset(activeWidth, centerY),
    )
}

/** A decoded waveform modulates the sine's amplitude. */
private fun DrawScope.drawWaveStyle(
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    phaseOffset: Float,
    activeBrush: Brush?,
    waveformData: FloatArray?,
    cache: WaveEnvelopeCache,
    thumbScale: Float = 1f,
) {
    if (size.width <= 0f) return
    val strokeWidth = 3.dp.toPx()
    val centerY = size.height / 2
    val thumbRadius = 6.dp.toPx() * thumbScale
    val maxAmplitude = (centerY - strokeWidth / 2f - 1.dp.toPx()).coerceAtLeast(1f)
    val step = 2.dp.toPx()
    val points = (size.width / step).toInt().coerceIn(2, MAX_WAVE_POINTS)
    val angularFrequency = WAVE_CYCLES * 2f * PI.toFloat() / size.width

    val envelope = if (cache.matches(size.width, points, waveformData)) {
        cache.envelope
    } else {
        buildWaveEnvelope(points, waveformData).also { cache.update(size.width, points, waveformData, it) }
    }

    val path = cache.path.apply { rewind() }
    for (i in 0..points) {
        val x = (i * size.width / points).coerceAtMost(size.width)
        val y = centerY + sin(x * angularFrequency + phaseOffset) * maxAmplitude * envelope[i]
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }

    val progressX = (size.width * progress).coerceIn(0f, size.width)
    val stroke = cache.strokeOf(strokeWidth)

    clipRect(right = progressX) {
        if (activeBrush != null) {
            drawPath(path = path, brush = activeBrush, style = stroke)
        } else {
            drawPath(path = path, color = activeColor, style = stroke)
        }
    }
    clipRect(left = progressX) {
        drawPath(path = path, color = inactiveColor, style = stroke)
    }

    val thumbY = centerY +
        sin(progressX * angularFrequency + phaseOffset) * maxAmplitude * envelopeAt(envelope, progress)
    drawCircle(color = activeColor, radius = thumbRadius, center = Offset(progressX, thumbY))
}

private fun envelopeAt(envelope: FloatArray, fraction: Float): Float {
    if (envelope.isEmpty()) return 1f
    val position = fraction.coerceIn(0f, 1f) * envelope.lastIndex
    val lower = position.toInt()
    val upper = (lower + 1).coerceAtMost(envelope.lastIndex)
    return envelope[lower] + (envelope[upper] - envelope[lower]) * (position - lower)
}

/** The averaging window spans about one half-cycle so each visible peak has its own height; no data gives 1. */
private fun buildWaveEnvelope(points: Int, waveformData: FloatArray?): FloatArray {
    val envelope = FloatArray(points + 1)
    if (waveformData == null || waveformData.isEmpty()) {
        envelope.fill(1f)
        return envelope
    }

    val window = (waveformData.size / (WAVE_CYCLES * 2f)).roundToInt().coerceAtLeast(1)
    val lastIndex = waveformData.size - 1
    for (i in envelope.indices) {
        val center = (i.toFloat() / points * lastIndex).roundToInt()
        var sum = 0f
        for (offset in -window..window) {
            sum += waveformData[(center + offset).coerceIn(0, lastIndex)]
        }
        val level = (sum / (window * 2 + 1)).coerceIn(0f, 1f)
        envelope[i] = WAVE_MIN_AMPLITUDE + level * (1f - WAVE_MIN_AMPLITUDE)
    }
    return envelope
}

private class WaveEnvelopeCache {
    val path = Path()
    private var stroke = Stroke()

    fun strokeOf(width: Float): Stroke {
        if (stroke.width != width) stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        return stroke
    }

    private var width = 0f
    private var points = -1
    private var data: FloatArray? = null
    var envelope: FloatArray = FloatArray(0)
        private set

    fun matches(width: Float, points: Int, data: FloatArray?): Boolean =
        width == this.width && points == this.points && data === this.data

    fun update(width: Float, points: Int, data: FloatArray?, envelope: FloatArray) {
        this.width = width
        this.points = points
        this.data = data
        this.envelope = envelope
    }
}

private class SoundBarCache {
    private var width = 0f
    private var density = -1
    private var data: FloatArray? = null
    var amps: FloatArray = FloatArray(0)
        private set

    fun matches(width: Float, density: Int, data: FloatArray): Boolean =
        width == this.width && density == this.density && data === this.data

    fun update(width: Float, density: Int, data: FloatArray, amps: FloatArray) {
        this.width = width
        this.density = density
        this.data = data
        this.amps = amps
    }
}

/** Bar width / gap (dp) per density step, sparsest first. */
private val SOUND_DENSITY_STEPS = listOf(
    5f to 8f,
    4f to 5f,
    3.5f to 3.5f,
    3f to 2f,
    2f to 1f,
    1.5f to 0.5f,
    1f to 0f,
)

fun soundDensityStep(density: Int): Int {
    val lastIndex = SOUND_DENSITY_STEPS.lastIndex
    return ((density.coerceIn(0, DENSITY_MAX) / DENSITY_MAX.toFloat()) * lastIndex).roundToInt()
        .coerceIn(0, lastIndex)
}

private fun DrawScope.drawSoundStyle(
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    activeBrush: Brush?,
    soundBarDensity: Int,
    shape: String,
    waveformData: FloatArray,
    cache: SoundBarCache,
) {
    val (barWidthDp, gapDp) = SOUND_DENSITY_STEPS[soundDensityStep(soundBarDensity)]
    val barWidth = barWidthDp.dp.toPx()
    val barStep = barWidth + gapDp.dp.toPx()
    val barCount = (size.width / barStep).toInt().coerceAtLeast(1)

    val amplitudes = if (cache.matches(size.width, soundBarDensity, waveformData)) {
        cache.amps
    } else {
        FloatArray(barCount) { i ->
            val waveIndex = (i.toFloat() / barCount * waveformData.size)
                .toInt()
                .coerceIn(0, waveformData.size - 1)
            waveformData[waveIndex].coerceIn(0f, 1f)
        }.also { cache.update(size.width, soundBarDensity, waveformData, it) }
    }

    if (shape == "envelope") {
        drawWaveformEnvelope(progress, activeColor, inactiveColor, activeBrush, amplitudes, barStep)
        return
    }

    val progressX = size.width * progress
    val minFraction = 0.08f
    val cornerRad = when (shape) {
        "blocks" -> CornerRadius.Zero
        else -> CornerRadius(barWidth / 2)
    }

    for (i in amplitudes.indices) {
        val x = i * barStep
        if (x > size.width) break
        val amp = minFraction + amplitudes[i] * (1f - minFraction)
        val isActive = x + barWidth <= progressX
        val brush = if (isActive) activeBrush else null
        val color = if (isActive) activeColor else inactiveColor

        when (shape) {
            "top" -> {
                val barHeight = size.height * TOP_BAR_HEIGHT_FRACTION * amp
                drawBar(brush, color, x, size.height - barHeight, barWidth, barHeight, cornerRad)
            }

            "mirror" -> {
                val gap = 2.dp.toPx()
                val half = ((size.height - gap) / 2f) * amp
                val centerY = size.height / 2
                drawBar(brush, color, x, centerY - gap / 2 - half, barWidth, half, cornerRad)
                drawBar(brush, color, x, centerY + gap / 2, barWidth, half, cornerRad)
            }

            else -> {
                val barHeight = size.height * 0.9f * amp
                drawBar(brush, color, x, (size.height - barHeight) / 2, barWidth, barHeight, cornerRad)
            }
        }
    }
}

private fun DrawScope.drawBar(
    brush: Brush?,
    color: Color,
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    cornerRadius: CornerRadius,
) {
    val safeHeight = height.coerceAtLeast(1f)
    if (brush != null) {
        drawRoundRect(
            brush = brush,
            topLeft = Offset(x, y),
            size = Size(width, safeHeight),
            cornerRadius = cornerRadius,
        )
    } else {
        drawRoundRect(
            color = color,
            topLeft = Offset(x, y),
            size = Size(width, safeHeight),
            cornerRadius = cornerRadius,
        )
    }
}

private fun DrawScope.drawWaveformEnvelope(
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    activeBrush: Brush?,
    amplitudes: FloatArray,
    step: Float,
) {
    if (amplitudes.isEmpty()) return
    val centerY = size.height / 2
    val maxHalf = size.height * ENVELOPE_MAX_HALF
    val minHalf = size.height * ENVELOPE_MIN_HALF

    val path = Path().apply {
        moveTo(0f, centerY - (minHalf + amplitudes[0] * (maxHalf - minHalf)))
        for (i in amplitudes.indices) {
            val x = (i * step).coerceAtMost(size.width)
            lineTo(x, centerY - (minHalf + amplitudes[i] * (maxHalf - minHalf)))
        }
        for (i in amplitudes.indices.reversed()) {
            val x = (i * step).coerceAtMost(size.width)
            lineTo(x, centerY + (minHalf + amplitudes[i] * (maxHalf - minHalf)))
        }
        close()
    }

    val progressX = size.width * progress
    clipRect(right = progressX) {
        if (activeBrush != null) drawPath(path, activeBrush) else drawPath(path, activeColor)
    }
    clipRect(left = progressX) {
        drawPath(path, inactiveColor)
    }
}

/** Dot radius / gap (dp) per density step, airiest first. */
private val DOTS_DENSITY_STEPS = listOf(
    5f to 13f,
    4f to 9f,
    3.5f to 6f,
    3f to 4f,
    2.5f to 3f,
    2f to 2.5f,
    1.5f to 1.5f,
)

fun dotsDensityStep(density: Int): Int {
    val lastIndex = DOTS_DENSITY_STEPS.lastIndex
    return ((density.coerceIn(0, DENSITY_MAX) / DENSITY_MAX.toFloat()) * lastIndex).roundToInt()
        .coerceIn(0, lastIndex)
}

private fun DrawScope.drawDotsStyle(
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    activeBrush: Brush? = null,
    dotsDensity: Int = 50,
) {
    val (radiusDp, gapDp) = DOTS_DENSITY_STEPS[dotsDensityStep(dotsDensity)]
    val dotRadius = radiusDp.dp.toPx()
    val dotStep = dotRadius * 2 + gapDp.dp.toPx()
    val centerY = size.height / 2

    val dotCount = (size.width / dotStep).toInt()
    val progressX = size.width * progress

    for (i in 0 until dotCount) {
        val x = i * dotStep + dotRadius
        val isActive = x <= progressX
        val isCurrentDot = isActive && (x + dotStep > progressX)

        val radius = if (isCurrentDot) dotRadius * 1.5f else dotRadius

        if (isActive && activeBrush != null) {
            drawCircle(
                brush = activeBrush,
                radius = radius,
                center = Offset(x, centerY),
            )
        } else {
            drawCircle(
                color = if (isActive) activeColor else inactiveColor,
                radius = radius,
                center = Offset(x, centerY),
            )
        }
    }
}
