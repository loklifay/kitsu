package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import dev.loklifay.kitsu.domain.model.Track
import kotlin.math.abs

private const val NEIGHBOUR_FADE = 0.45f

data class CarouselSlots(val previous: Track?, val current: Track?, val next: Track?)

/**
 * Three slots keyed by `basePage + page`, so a finished skip hands the loaded slot to the centre.
 * [offsetPx] is read in the draw phase; [content] learns if its slot is the centre, as `slots.current` lags a skip.
 */
@Composable
fun TrackCarousel(
    slots: CarouselSlots,
    basePage: Int,
    offsetPx: () -> Float,
    pageWidthPx: Float,
    modifier: Modifier = Modifier,
    showNeighbours: Boolean = true,
    content: @Composable (track: Track?, isCurrent: Boolean) -> Unit,
) {
    // The playing track comes last: it is drawn on top and alone gives the carousel its size.
    val pages = buildList {
        if (showNeighbours) {
            slots.previous?.let { add(-1 to it) }
            slots.next?.let { add(1 to it) }
        }
        add(0 to slots.current)
    }

    Box(modifier = modifier) {
        pages.forEach { (page, item) ->
            key(basePage + page) {
                CarouselSlot(
                    slotOffsetPx = page * pageWidthPx,
                    offsetPx = offsetPx,
                    pageWidthPx = pageWidthPx,
                    modifier = if (page == 0) Modifier else Modifier.matchParentSize(),
                ) {
                    content(item, page == 0)
                }
            }
        }
    }
}

@Composable
private fun CarouselSlot(
    slotOffsetPx: Float,
    offsetPx: () -> Float,
    pageWidthPx: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.graphicsLayer {
            val distance = offsetPx() + slotOffsetPx
            translationX = distance
            // A fully off-screen slot at partial alpha still costs an offscreen pass per frame; at 0 it is skipped.
            alpha = if (abs(distance) >= pageWidthPx) 0f else 1f - abs(distance) / pageWidthPx * NEIGHBOUR_FADE
        },
    ) {
        content()
    }
}
