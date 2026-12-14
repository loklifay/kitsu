package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.service.playback.AbRepeatState
import dev.loklifay.kitsu.ui.components.common.ControlButton
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.util.formatDuration
import kotlinx.coroutines.flow.StateFlow

/** A-B points are shown to a tenth of a second so a half-second nudge is visible. */
internal fun formatLoopPoint(positionMs: Long): String {
    val tenths = (positionMs.coerceAtLeast(0L) % MILLIS_PER_SECOND) / TENTH_MS
    return "${positionMs.formatDuration()}.$tenths"
}

/** The loop under the seek bar: A and B pills with half-second steps, loop count, save as zone bookmark, clear. */
@Composable
fun AbRepeatControls(
    state: AbRepeatState,
    durationMs: Long,
    accentColor: Color,
    onSetB: () -> Unit,
    onNudgeA: (Long) -> Unit,
    onNudgeB: (Long) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    /** Collected inside the strip so the ticks do not recompose the controls. */
    positionFlow: StateFlow<Long>? = null,
    /** Null for a track without a library row. */
    onSaveAsBookmark: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Same inset as the seek bar above.
            .padding(horizontal = 20.dp),
    ) {
        val pointA = state.pointAMs ?: return@Column
        if (durationMs > 0) {
            AbRepeatMarkers(
                pointAMs = pointA,
                pointBMs = state.pointBMs,
                durationMs = durationMs,
                accentColor = accentColor,
                positionFlow = positionFlow,
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LoopPointPill(
                label = stringResource(R.string.ab_point_a, formatLoopPoint(pointA)),
                accentColor = accentColor,
                onNudge = onNudgeA,
                modifier = Modifier.weight(1f),
            )
            val pointB = state.pointBMs
            if (pointB != null) {
                LoopPointPill(
                    label = stringResource(R.string.ab_point_b, formatLoopPoint(pointB)),
                    accentColor = accentColor,
                    onNudge = onNudgeB,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = PILL_ALPHA)),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    ControlButton(onClick = onSetB, size = PILL_HEIGHT, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.ab_set_b),
                            color = Color.White.copy(alpha = LABEL_ALPHA),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.isActive) {
                Text(
                    text = stringResource(R.string.ab_loop_count, state.loopCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = accentColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (state.isActive && onSaveAsBookmark != null) {
                ControlButton(onClick = onSaveAsBookmark, size = ICON_SIZE) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_bookmark_plus),
                        contentDescription = stringResource(R.string.ab_save_bookmark),
                        tint = Color.White.copy(alpha = LABEL_ALPHA),
                        modifier = Modifier.size(ICON_SIZE),
                    )
                }
            }
            ControlButton(onClick = onClear, size = ICON_SIZE) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_x),
                    contentDescription = stringResource(R.string.ab_clear),
                    tint = Color.White.copy(alpha = LABEL_ALPHA),
                    modifier = Modifier.size(ICON_SIZE),
                )
            }
        }
    }
}

@Composable
private fun LoopPointPill(label: String, accentColor: Color, onNudge: (Long) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = PILL_ALPHA)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(onClick = { onNudge(-NUDGE_MS) }, size = PILL_HEIGHT) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_minus),
                contentDescription = stringResource(R.string.ab_nudge_back, label),
                tint = Color.White.copy(alpha = LABEL_ALPHA),
                modifier = Modifier.size(NUDGE_ICON_SIZE),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = accentColor,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        ControlButton(onClick = { onNudge(NUDGE_MS) }, size = PILL_HEIGHT) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_plus),
                contentDescription = stringResource(R.string.ab_nudge_forward, label),
                tint = Color.White.copy(alpha = LABEL_ALPHA),
                modifier = Modifier.size(NUDGE_ICON_SIZE),
            )
        }
    }
}

/** One Canvas, so fractions land exactly where the seek bar puts them. */
@Composable
private fun AbRepeatMarkers(
    pointAMs: Long,
    pointBMs: Long?,
    durationMs: Long,
    accentColor: Color,
    positionFlow: StateFlow<Long>?,
) {
    val positionMs by positionFlow?.collectAsStateWithLifecycle() ?: remember { mutableLongStateOf(0L) }

    val aFraction = (pointAMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val bFraction = pointBMs?.let { (it.toFloat() / durationMs).coerceIn(0f, 1f) }

    val trackColor = Color.White.copy(alpha = 0.15f)
    val spanColor = accentColor.copy(alpha = 0.35f)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(STRIP_HEIGHT)
            .clearAndSetSemantics {},
    ) {
        val radius = size.height / 2
        val corner = CornerRadius(radius, radius)
        val playFraction = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

        drawRoundRect(color = trackColor, cornerRadius = corner)

        if (bFraction != null) {
            drawRect(
                color = spanColor,
                topLeft = Offset(aFraction * size.width, 0f),
                size = Size((bFraction - aFraction) * size.width, size.height),
            )
        }

        drawTick(aFraction, accentColor)
        bFraction?.let { drawTick(it, accentColor) }

        // The position is drawn above the span so it stays visible inside the highlighted stretch.
        drawCircle(
            color = Color.White,
            radius = radius,
            center = Offset(playFraction * size.width, size.height / 2),
        )
    }
}

private fun DrawScope.drawTick(fraction: Float, color: Color) {
    val width = TICK_WIDTH.toPx()
    // Clamped so a point at either end keeps its full width.
    val left = (fraction * size.width - width / 2).coerceIn(0f, size.width - width)
    drawRect(color = color, topLeft = Offset(left, 0f), size = Size(width, size.height))
}

private val STRIP_HEIGHT = 6.dp
private val TICK_WIDTH = 3.dp
private val PILL_HEIGHT = 36.dp
private val ICON_SIZE = 22.dp
private val NUDGE_ICON_SIZE = 18.dp
private const val PILL_ALPHA = 0.1f
private const val LABEL_ALPHA = 0.8f
private const val NUDGE_MS = 500L
private const val MILLIS_PER_SECOND = 1_000L
private const val TENTH_MS = 100L
