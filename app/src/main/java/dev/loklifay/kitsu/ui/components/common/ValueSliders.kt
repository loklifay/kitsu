package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * A [Slider] driven by its caller's [value], as Material3 1.4's value overload was. Given an `onValueChange`,
 * the state-based slider reports a drag instead of moving, so the thumb follows [value] once the caller takes it.
 */
@Composable
fun ValueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    SideEffect { state.value = value }
    Slider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
        interactionSource = interactionSource,
    )
}

/** A [RangeSlider] driven by its caller's [value], as [ValueSlider] is, that keeps its drag inside a list. */
@Composable
fun ValueRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val state = remember(steps, valueRange) { RangeSliderState(value.start, value.endInclusive, steps, valueRange) }
    SideEffect {
        // Each end is clamped by the other, so the one moving away goes first.
        if (value.start > state.endValue) {
            state.endValue = value.endInclusive
            state.startValue = value.start
        } else {
            state.startValue = value.start
            state.endValue = value.endInclusive
        }
    }
    RangeSlider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier.holdsGestureOnceTaken(),
        onValueChangeFinished = onValueChangeFinished,
    )
}

/**
 * Keeps a `RangeSlider` in a scrolling list from losing the drag: material3 1.5.0 still lets a vertical parent
 * scroll under a held thumb (`ValueSlidersTest`), so the rest is consumed here on the Main pass (Final is too late).
 */
private fun Modifier.holdsGestureOnceTaken(): Modifier = pointerInput(Unit) {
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
