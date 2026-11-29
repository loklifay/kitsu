package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Keeps a `RangeSlider` in a scrolling list from losing the drag: material3 1.4.0 consumes only the slop-check
 * change, so the rest is consumed here on the Main pass (the Final pass is too late).
 */
fun Modifier.holdsGestureOnceTaken(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var taken = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Main)
            if (event.changes.any { it.isConsumed }) taken = true
            if (taken) event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}
