package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first

/**
 * The setting the current screen was opened for from search, by [title], and whether its tile has been
 * composed yet (in a lazy list, only once it comes near).
 */
class SettingsSearchHit(val title: String) {
    var found by mutableStateOf(false)

    /** How much of the list the top bar and the floating bottom stack cover. */
    var cover by mutableStateOf(SettingsListCover())

    /**
     * True while the card holding the setting opens for it. A list drops a scroll request past its
     * current end, so the tile asks once the card is open.
     */
    var opening by mutableStateOf(false)
}

data class SettingsListCover(val top: Dp = 0.dp, val bottom: Dp = 0.dp)

/** The search hit this screen was opened for, or null. */
val LocalSettingsSearchTarget = compositionLocalOf<SettingsSearchHit?> { null }

/** Scrolls this tile into view clear of the overlaid bars and flashes it while it is the search target. */
@Composable
fun Modifier.settingsSearchTarget(title: String): Modifier {
    val hit = LocalSettingsSearchTarget.current
    val matched = hit?.title == title
    val density = LocalDensity.current
    val requester = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val highlight by animateColorAsState(
        targetValue = if (matched) {
            MaterialTheme.colorScheme.primary.copy(alpha = HIGHLIGHT_ALPHA)
        } else {
            Color.Transparent
        },
        animationSpec = tween(if (matched) HIGHLIGHT_IN_MS else HIGHLIGHT_OUT_MS),
        label = "settings_search_highlight",
    )

    LaunchedEffect(matched) {
        if (!matched || hit == null) return@LaunchedEffect
        hit.found = true
        snapshotFlow { hit.opening }.first { !it }
        val placed = snapshotFlow { size }.first { it != IntSize.Zero }
        val (above, below) = with(density) { hit.cover.top.toPx() to hit.cover.bottom.toPx() }
        requester.bringIntoView(Rect(0f, -above, placed.width.toFloat(), placed.height + below))
    }

    return bringIntoViewRequester(requester)
        .onSizeChanged { size = it }
        .background(highlight)
}

private const val HIGHLIGHT_ALPHA = 0.16f
private const val HIGHLIGHT_IN_MS = 200
private const val HIGHLIGHT_OUT_MS = 700
