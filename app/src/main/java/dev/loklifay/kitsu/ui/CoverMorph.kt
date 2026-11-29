package dev.loklifay.kitsu.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage

/**
 * The cover flying from the mini-player to the full player; both ends are resolved every frame, and
 * are deliberately not snapshot state.
 */
@Stable
class CoverMorph internal constructor(private val reveal: PlayerReveal) {
    private var flight: LayoutCoordinates? = null
    private var source: LayoutCoordinates? = null
    private var target: LayoutCoordinates? = null
    private var sourceCornerPx = 0f
    private var targetCornerPx = 0f

    /** Where the flying cover is now, or null when it is not flying and both covers show themselves. */
    internal fun frame(): Pair<Rect, Float>? {
        val fraction = reveal.fraction
        if (fraction <= 0f || fraction >= 1f) return null
        val flight = flight?.takeIf { it.isAttached } ?: return null
        val from = source?.takeIf { it.isAttached }?.let(flight::localBoundingBoxOf)
        val to = target?.takeIf { it.isAttached }?.let(flight::localBoundingBoxOf)
        // Ease-out: the cover lands before the sheet does.
        val progress = 1f - (1f - fraction) * (1f - fraction)
        return if (from != null && to != null) {
            lerp(from, to, progress) to lerp(sourceCornerPx, targetCornerPx, progress)
        } else {
            null
        }
    }

    /** The mini-player's cover: where the flight starts, hidden while it flies. */
    fun sourceModifier(corner: Dp): Modifier = Modifier.onPlaced {
        source = it
    }.graphicsLayer {
        sourceCornerPx = corner.toPx()
        alpha = if (frame() == null) 1f else 0f
    }

    /** The player's cover: where the flight lands, hidden until it has. */
    fun targetModifier(corner: Dp): Modifier = Modifier.onPlaced {
        target = it
    }.graphicsLayer {
        targetCornerPx = corner.toPx()
        alpha = if (frame() == null) 1f else 0f
    }

    internal fun attachFlight(coordinates: LayoutCoordinates?) {
        flight = coordinates
    }
}

/**
 * The flying cover, drawn over everything else. Composed at rest too, so the image is decoded before a drag begins.
 * Laid out once at full width and only scaled.
 */
@Composable
fun CoverFlight(morph: CoverMorph, artworkUri: String?, modifier: Modifier = Modifier) {
    if (artworkUri == null) return
    DisposableEffect(morph) { onDispose { morph.attachFlight(null) } }
    Box(modifier = modifier.fillMaxSize().onPlaced(morph::attachFlight)) {
        AsyncImage(
            model = artworkUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                // Resolved at draw time: layer blocks run in no set order, so the sheet may not have moved yet.
                .drawWithContent {
                    val (rect, cornerPx) = morph.frame() ?: return@drawWithContent
                    val scaleX = rect.width / size.width
                    val scaleY = rect.height / size.height
                    val clip = Path().apply {
                        addRoundRect(RoundRect(size.toRect(), CornerRadius(cornerPx / scaleX, cornerPx / scaleY)))
                    }
                    withTransform({
                        translate(rect.left, rect.top)
                        scale(scaleX, scaleY, pivot = Offset.Zero)
                        clipPath(clip)
                    }) {
                        this@drawWithContent.drawContent()
                    }
                },
        )
    }
}
