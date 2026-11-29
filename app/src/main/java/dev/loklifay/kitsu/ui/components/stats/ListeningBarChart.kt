package dev.loklifay.kitsu.ui.components.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.theme.currentMotion

/**
 * The [accentIndex] bar is in full colour.
 * A tap names a bar with [describe]; each bar is a TalkBack node saying the same.
 */
@Composable
fun ListeningBarChart(
    values: List<Float>,
    labels: List<String>,
    describe: (Int) -> String,
    modifier: Modifier = Modifier,
    accentIndex: Int = -1,
    chartHeight: Dp = 96.dp,
) {
    val accent = MaterialTheme.colorScheme.primary
    val quiet = accent.copy(alpha = QUIET_ALPHA)
    val empty = accent.copy(alpha = EMPTY_ALPHA)
    val selectedColor = MaterialTheme.colorScheme.tertiary
    val peak = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
    var picked by remember(values.size) { mutableStateOf<Int?>(null) }

    val motion = currentMotion()
    val growth = remember { Animatable(1f) }
    LaunchedEffect(values) {
        if (motion.decorates) {
            growth.snapTo(0f)
            growth.animateTo(1f, tween(GROW_MS))
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = picked?.let(describe).orEmpty(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        )
        Box(modifier = Modifier.fillMaxWidth().height(chartHeight)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val count = values.size
                if (count == 0) return@Canvas
                val slot = size.width / count
                val gap = (slot * GAP_SHARE).coerceAtMost(6.dp.toPx())
                val barWidth = slot - gap
                val stub = 2.dp.toPx()
                values.forEachIndexed { index, value ->
                    val height = if (value > 0f) {
                        (size.height * value / peak * growth.value).coerceAtLeast(stub)
                    } else {
                        stub
                    }
                    drawRoundRect(
                        color = when {
                            index == picked -> selectedColor
                            value <= 0f -> empty
                            index == accentIndex || accentIndex < 0 -> accent
                            else -> quiet
                        },
                        topLeft = Offset(index * slot + gap / 2, size.height - height),
                        size = Size(barWidth, height),
                        cornerRadius = CornerRadius(barWidth / CORNER_DIVISOR),
                    )
                }
            }
            Row(modifier = Modifier.fillMaxSize()) {
                values.indices.forEach { index ->
                    val description = describe(index)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(role = Role.Button) { picked = if (picked == index) null else index }
                            .semantics {
                                contentDescription = description
                                selected = picked == index
                            },
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            labels.forEachIndexed { index, label ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                    if (label.isNotEmpty()) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (index == accentIndex) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

private const val QUIET_ALPHA = 0.55f
private const val EMPTY_ALPHA = 0.15f
private const val GAP_SHARE = 0.25f
private const val CORNER_DIVISOR = 4f
private const val GROW_MS = 450
