package dev.loklifay.kitsu.ui.screens.playlists

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics

/** Brings row [index] of the [count] trailing track rows into view, a third of the way down. */
suspend fun LazyListState.scrollToTrackRow(index: Int, count: Int) {
    if (index < 0 || count <= 0) return
    val leading = layoutInfo.totalItemsCount - count
    val third = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset) / THIRD
    animateScrollToItem((leading + index).coerceAtLeast(0), scrollOffset = -third)
}

/**
 * Double tap on the header jumps to the playing track; TalkBack gets a custom action under [label].
 * The detector starts once, so [onJump] must read the playing row when it runs.
 */
fun Modifier.doubleTapToPlaying(label: String, onJump: () -> Unit): Modifier = semantics {
    customActions = listOf(
        CustomAccessibilityAction(label) {
            onJump()
            true
        },
    )
}.pointerInput(Unit) { detectTapGestures(onDoubleTap = { onJump() }) }

private const val THIRD = 3
