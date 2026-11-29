package dev.loklifay.kitsu.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/** The WCAG contrast ratio of two colours, 1 to 21. */
fun contrastRatio(first: Color, second: Color): Float {
    val a = first.luminance()
    val b = second.luminance()
    return (max(a, b) + RELATIVE_OFFSET) / (min(a, b) + RELATIVE_OFFSET)
}

/** Black or white, whichever reads better on [accent]: a yellow takes black, a deep blue white. */
fun contentColorOn(accent: Color): Color =
    if (contrastRatio(accent, Color.Black) >= contrastRatio(accent, Color.White)) Color.Black else Color.White

/**
 * [this] moved away from [content] until the pair reaches [target] (darker under white text, lighter
 * under black) for the high-contrast setting; an accent that already reaches it is left as it is.
 */
fun Color.withContrastAgainst(content: Color, target: Float = HIGH_CONTRAST_RATIO): Color {
    val away = if (content.luminance() > HALF) Color.Black else Color.White
    var step = 0
    var shifted = this
    while (contrastRatio(shifted, content) < target && step < SHIFT_STEPS) {
        step++
        shifted = lerp(this, away, step.toFloat() / SHIFT_STEPS)
    }
    return shifted
}

/** WCAG AA for normal text. */
const val HIGH_CONTRAST_RATIO = 4.5f

/** WCAG AA for large text and for graphics such as a progress strip. */
const val NON_TEXT_CONTRAST_RATIO = 3f

private const val RELATIVE_OFFSET = 0.05f
private const val HALF = 0.5f
private const val SHIFT_STEPS = 20
