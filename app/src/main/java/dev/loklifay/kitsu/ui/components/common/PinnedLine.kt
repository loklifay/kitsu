package dev.loklifay.kitsu.ui.components.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.roundToInt

/** Latin only, so the sample resolves to the style's own font, not a fallback. */
private const val METRICS_SAMPLE = "Ag"

private data class LineAnchor(val height: Int, val baseline: Int)

/**
 * Pins one line to the style's own box and baseline so a CJK or emoji fallback font cannot shift it.
 * Single-line content only.
 */
@Composable
fun Modifier.pinnedLine(style: TextStyle): Modifier {
    val measurer = rememberTextMeasurer()
    val anchor = remember(style, measurer) {
        val line = measurer.measure(METRICS_SAMPLE, style)
        LineAnchor(line.size.height, line.firstBaseline.roundToInt())
    }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val baseline = placeable[FirstBaseline]
        val top = if (baseline == AlignmentLine.Unspecified) 0 else anchor.baseline - baseline
        layout(placeable.width, anchor.height) { placeable.place(0, top) }
    }
}
