package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.DurationBands
import dev.loklifay.kitsu.domain.model.DurationScale
import dev.loklifay.kitsu.ui.components.common.ValueRangeSlider
import kotlin.math.sqrt

/**
 * Both duration limits on one range slider over a length histogram; changes are reported on release.
 * The dragged range stays shown until the stored one matches it or [refusals] grows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DurationRangeTile(
    minTitle: String,
    maxTitle: String,
    minSeconds: Int,
    maxMinutes: Int,
    bands: DurationBands,
    formatSeconds: (Int) -> String,
    noLimitLabel: String,
    onRangeChange: (minSeconds: Int, maxMinutes: Int) -> Unit,
    modifier: Modifier = Modifier,
    refusals: Int = 0,
    icon: ImageVector? = null,
) {
    val stored = DurationScale.positionOfMin(minSeconds) to DurationScale.positionOfMax(maxMinutes)
    var dragged by remember(stored, refusals) { mutableStateOf<Pair<Int, Int>?>(null) }

    val (minPosition, maxPosition) = dragged ?: stored
    val leaving = bands.outside(minPosition, maxPosition)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .settingsSearchTarget(minTitle)
            .settingsSearchTarget(maxTitle)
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
            LimitLabel(minTitle, formatSeconds(DurationScale.minSecondsAt(minPosition)), Modifier.weight(1f))
            LimitLabel(
                title = maxTitle,
                value = DurationScale.secondsAt(maxPosition)?.let(formatSeconds) ?: noLimitLabel,
                modifier = Modifier.weight(1f),
                alignEnd = true,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        DurationHistogram(bands = bands.counts, minPosition = minPosition, maxPosition = maxPosition)
        ValueRangeSlider(
            value = minPosition.toFloat()..maxPosition.toFloat(),
            onValueChange = { range ->
                val min = DurationScale.snapMin(range.start)
                val max = DurationScale.snapMax(range.endInclusive).coerceAtLeast(min + 1)
                dragged = min to DurationScale.snapMax(max.toFloat())
            },
            onValueChangeFinished = {
                dragged?.let { (min, max) ->
                    onRangeChange(DurationScale.minSecondsAt(min), DurationScale.maxMinutesAt(max))
                }
            },
            valueRange = 0f..DurationScale.NO_MAX.toFloat(),
        )
        Text(
            text = if (leaving > 0) {
                pluralStringResource(R.plurals.library_duration_leaving, leaving, leaving, bands.total)
            } else {
                pluralStringResource(R.plurals.library_duration_all_stay, bands.total, bands.total)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (leaving > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LimitLabel(title: String, value: String, modifier: Modifier = Modifier, alignEnd: Boolean = false) {
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** One bar per band between stops, square-rooted so a handful of short clips still shows. */
@Composable
private fun DurationHistogram(bands: List<Int>, minPosition: Int, maxPosition: Int) {
    val inside = MaterialTheme.colorScheme.primary
    val outside = MaterialTheme.colorScheme.outlineVariant
    val peak = sqrt((bands.maxOrNull() ?: 0).toFloat()).coerceAtLeast(1f)
    val insideColor by animateColorAsState(inside, label = "histogram_inside")
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = THUMB_INSET)
            .clearAndSetSemantics {},
    ) {
        if (bands.isEmpty()) return@Canvas
        val slot = size.width / bands.size
        val gap = 2.dp.toPx()
        bands.forEachIndexed { band, count ->
            if (count == 0) return@forEachIndexed
            val height = (sqrt(count.toFloat()) / peak * size.height).coerceAtLeast(2.dp.toPx())
            drawRoundRect(
                color = if (band >= minPosition && band < maxPosition) insideColor else outside,
                topLeft = Offset(band * slot + gap / 2, size.height - height),
                size = Size(slot - gap, height),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
    }
}

/** Keeps the bars under the slider's track, which stops short of the thumbs at both ends. */
private val THUMB_INSET = 10.dp
