package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private val ILLUSTRATION_SHAPE = RoundedCornerShape(KitsuRadius.XL)

/** Example levels, in dB from the target: a loud single, two tracks of one album, an untagged file. */
private val LEVELS_BEFORE = floatArrayOf(6f, -1f, -7f, 4f)
private const val ALBUM_FIRST = 1
private const val ALBUM_LAST = 2
private const val UNTAGGED = 3

/** Where each [LEVELS_BEFORE] track ends up: track gain targets plus [preampDb], album gain keeps differences. */
internal fun loudnessAfter(mode: ReplayGainMode, preampDb: Int, untaggedDb: Int): FloatArray {
    if (mode == ReplayGainMode.OFF) return LEVELS_BEFORE.copyOf()
    val albumShift = -(LEVELS_BEFORE[ALBUM_FIRST] + LEVELS_BEFORE[ALBUM_LAST]) / 2
    return FloatArray(LEVELS_BEFORE.size) { index ->
        when {
            index == UNTAGGED -> LEVELS_BEFORE[index] + untaggedDb
            mode == ReplayGainMode.TRACK || index !in ALBUM_FIRST..ALBUM_LAST -> preampDb.toFloat()
            else -> LEVELS_BEFORE[index] + albumShift + preampDb
        }
    }
}

/** Four tracks as recorded (outline) and as they will sound (filled) over the target line; nothing is measured. */
@Composable
fun LoudnessIllustration(
    mode: ReplayGainMode,
    preampDb: Int,
    untaggedDb: Int,
    labels: List<String>,
    modifier: Modifier = Modifier,
) {
    val after = loudnessAfter(mode, preampDb, untaggedDb)
    val animated = after.map { animateFloatAsState(it, label = "loudness_bar").value }
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val muted = MaterialTheme.colorScheme.tertiary
    val targetLine = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = ILLUSTRATION_SHAPE, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .clearAndSetSemantics {},
            ) {
                val slot = size.width / LEVELS_BEFORE.size
                val barWidth = slot * BAR_SHARE
                val levelToY = { db: Float ->
                    size.height * (1f - ((db - DB_FLOOR) / (DB_CEILING - DB_FLOOR)).coerceIn(0f, 1f))
                }
                val targetY = levelToY(if (mode == ReplayGainMode.OFF) 0f else preampDb.toFloat())
                drawLine(
                    color = targetLine.copy(alpha = 0.6f),
                    start = Offset(0f, targetY),
                    end = Offset(size.width, targetY),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
                )
                LEVELS_BEFORE.forEachIndexed { index, before ->
                    val left = index * slot + (slot - barWidth) / 2
                    val beforeY = levelToY(before)
                    drawRoundRect(
                        color = outline.copy(alpha = 0.5f),
                        topLeft = Offset(left, beforeY),
                        size = Size(barWidth, size.height - beforeY),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    val afterY = levelToY(animated[index])
                    drawRoundRect(
                        color = (if (index == UNTAGGED) muted else primary).copy(alpha = 0.85f),
                        topLeft = Offset(left + barWidth * INNER_INSET, afterY),
                        size = Size(barWidth * (1 - INNER_INSET * 2), size.height - afterY),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                labels.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** A track's level over time, in dB: a quiet hiss rising into the intro, the body, a fade to nothing. */
internal val SILENCE_PROFILE_DB = FloatArray(PROFILE_POINTS) { index ->
    val x = index / (PROFILE_POINTS - 1f)
    val grain = HISS_DEPTH * sin(index * GRAIN_RATE)
    when {
        x < INTRO_END -> SILENT_DB + (INTRO_RISE * (x / INTRO_END) * (x / INTRO_END)) + grain
        x > OUTRO_START -> BODY_DB - FADE_DEPTH * ((x - OUTRO_START) / (1f - OUTRO_START)) + grain
        else -> BODY_DB + BODY_SWING * sin(x * BODY_RATE) + grain
    }
}

/** The part of [levels] that stays: from the first point at or above [thresholdDb] to the last one. */
internal fun keptSpan(levels: FloatArray, thresholdDb: Int, trimStart: Boolean, trimEnd: Boolean): IntRange {
    val first = if (trimStart) levels.indexOfFirst { it >= thresholdDb }.coerceAtLeast(0) else 0
    val last = levels.indexOfLast { it >= thresholdDb }.takeIf { trimEnd && it >= 0 } ?: levels.lastIndex
    return first..maxOf(first, last)
}

/** A mirrored waveform with dimmed silent ends and a draggable threshold; [onThresholdChange] fires on lift. */
@Composable
fun SilenceIllustration(
    thresholdDb: Int,
    thresholdRange: IntRange,
    trimStart: Boolean,
    trimEnd: Boolean,
    thresholdLabel: String,
    formatDb: (Int) -> String,
    onThresholdChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragged by remember(thresholdDb) { mutableIntStateOf(thresholdDb) }
    val currentOnChange by rememberUpdatedState(onThresholdChange)
    val kept = keptSpan(SILENCE_PROFILE_DB, dragged, trimStart, trimEnd)
    val primary = MaterialTheme.colorScheme.primary
    val cut = MaterialTheme.colorScheme.error
    val lineColor = MaterialTheme.colorScheme.onSurface
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = lineColor)
    Surface(shape = ILLUSTRATION_SHAPE, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics {
                    contentDescription = thresholdLabel
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        dragged.toFloat(),
                        thresholdRange.first.toFloat()..thresholdRange.last.toFloat(),
                        thresholdRange.last - thresholdRange.first - 1,
                    )
                    setProgress { target ->
                        currentOnChange(target.roundToInt().coerceIn(thresholdRange))
                        true
                    }
                }
                .pointerInput(thresholdRange) {
                    val toDb = { y: Float ->
                        val share = abs(y - size.height / 2f) / (size.height / 2f)
                        (DB_SILENCE_FLOOR + share * -DB_SILENCE_FLOOR).roundToInt().coerceIn(thresholdRange)
                    }
                    detectVerticalDragGestures(
                        onDragEnd = { currentOnChange(dragged) },
                        onDragCancel = { dragged = thresholdDb },
                    ) { change, _ ->
                        change.consume()
                        dragged = toDb(change.position.y)
                    }
                },
        ) {
            val centre = size.height / 2
            val step = size.width / SILENCE_PROFILE_DB.size
            val shareOf = { db: Float -> ((db - DB_SILENCE_FLOOR) / -DB_SILENCE_FLOOR).coerceIn(0f, 1f) }
            SILENCE_PROFILE_DB.forEachIndexed { index, db ->
                val half = (shareOf(db) * centre).coerceAtLeast(1.dp.toPx())
                drawRoundRect(
                    color = if (index in kept) primary else cut.copy(alpha = 0.35f),
                    topLeft = Offset(index * step + step * 0.2f, centre - half),
                    size = Size(step * 0.6f, half * 2),
                    cornerRadius = CornerRadius(step * 0.3f),
                )
            }
            val lineHalf = shareOf(dragged.toFloat()) * centre
            listOf(centre - lineHalf, centre + lineHalf).forEach { y ->
                drawLine(
                    color = lineColor.copy(alpha = 0.8f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
            val text = textMeasurer.measure(formatDb(dragged), labelStyle)
            val labelTop = centre - lineHalf - text.size.height - 2.dp.toPx()
            drawText(text, topLeft = Offset(size.width - text.size.width, labelTop))
        }
    }
}

private const val BAR_SHARE = 0.5f
private const val INNER_INSET = 0.18f
private const val DB_FLOOR = -12f
private const val DB_CEILING = 10f

private const val PROFILE_POINTS = 96
private const val DB_SILENCE_FLOOR = -80f
private const val SILENT_DB = -74f
private const val INTRO_END = 0.16f
private const val INTRO_RISE = 52f
private const val OUTRO_START = 0.8f
private const val BODY_DB = -18f
private const val BODY_SWING = 6f
private const val BODY_RATE = 23f
private const val FADE_DEPTH = 58f
private const val HISS_DEPTH = 4f
private const val GRAIN_RATE = 2.7f
