package dev.loklifay.kitsu.ui.screens.player.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.compose.SubcomposeAsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.currentMotion
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Grows out of [originBounds] (the card, in root coordinates) and shrinks back; drawn in the player's own window. */
@Composable
fun FullscreenArtwork(
    artworkUri: String,
    albumTitle: String?,
    originBounds: Rect?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val motion = currentMotion()
    val scope = rememberCoroutineScope()
    val appear = remember { Animatable(0f) }
    val appearSpec = motion.spec(tween<Float>(APPEAR_MS))
    val dismiss by rememberUpdatedState(onDismiss)
    var closing by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var imageBounds by remember { mutableStateOf<Rect?>(null) }
    var screenHeight by remember { mutableFloatStateOf(1f) }
    val touchSlop = LocalViewConfiguration.current.touchSlop

    LaunchedEffect(Unit) { appear.animateTo(1f, appearSpec) }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            appear.animateTo(0f, appearSpec)
            dismiss()
        }
    }

    BackHandler(onBack = ::close)

    val savedMessage = stringResource(R.string.artwork_saved)
    val failedMessage = stringResource(R.string.artwork_failed)
    val title = albumTitle ?: stringResource(R.string.player_show_artwork)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { screenHeight = it.size.height.toFloat().coerceAtLeast(1f) }
            .drawBehind {
                val fade = 1f - (abs(dragY) / screenHeight * DRAG_FADE).coerceIn(0f, 1f)
                drawRect(Color.Black.copy(alpha = BACKDROP_ALPHA * appear.value * fade))
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { close() },
                    onDoubleTap = {
                        val zoomed = zoom > 1f
                        scope.launch {
                            animate(zoom, if (zoomed) 1f else DOUBLE_TAP_ZOOM) { value, _ -> zoom = value }
                        }
                        if (zoomed) pan = Offset.Zero
                    },
                )
            }
            // After the tap detector, so it sees moves first and consumes them: a pinch or drag is not also a tap.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var dragging = false
                    var travel = 0f
                    do {
                        val event = awaitPointerEvent()
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        if (event.changes.size > 1 || zoom > 1f) {
                            zoom = (zoom * zoomChange).coerceIn(1f, MAX_ZOOM)
                            pan = if (zoom > 1f) pan + panChange else Offset.Zero
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else {
                            travel += panChange.y
                            if (!dragging && abs(travel) > touchSlop) dragging = true
                            if (dragging) {
                                dragY += panChange.y
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (dragging) {
                        if (abs(dragY) > screenHeight * DISMISS_SHARE) {
                            close()
                        } else {
                            scope.launch { animate(dragY, 0f) { value, _ -> dragY = value } }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Outer layer: the flight between the card and the full width. Inner layer: zoom, pan and
        // the swipe, around the image's own centre.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .onGloballyPositioned { imageBounds = it.boundsInRoot() }
                .graphicsLayer {
                    val target = imageBounds
                    val progress = appear.value
                    if (originBounds != null && target != null && target.width > 0f) {
                        transformOrigin = TransformOrigin(0f, 0f)
                        val scale = lerp(originBounds.width / target.width, 1f, progress)
                        scaleX = scale
                        scaleY = scale
                        translationX = lerp(originBounds.left - target.left, 0f, progress)
                        translationY = lerp(originBounds.top - target.top, 0f, progress)
                    } else {
                        alpha = progress
                        scaleX = lerp(ENTER_SCALE, 1f, progress)
                        scaleY = lerp(ENTER_SCALE, 1f, progress)
                    }
                },
        ) {
            SubcomposeAsyncImage(
                model = artworkUri,
                contentDescription = albumTitle,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = pan.x
                        translationY = pan.y + dragY
                    },
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(8.dp)
                .graphicsLayer { alpha = appear.value },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ArtworkButton(Lucide.drawable.lucide_ic_image_down, stringResource(R.string.artwork_save)) {
                scope.launch {
                    val saved = saveArtworkToGallery(context, artworkUri, title)
                    if (saved) {
                        ToastManager.show(savedMessage, ToastType.SUCCESS)
                    } else {
                        ToastManager.show(failedMessage, ToastType.ERROR)
                    }
                }
            }
            ArtworkButton(Lucide.drawable.lucide_ic_share_2, stringResource(R.string.artwork_share)) {
                scope.launch {
                    if (!shareArtwork(context, artworkUri, title)) ToastManager.show(failedMessage, ToastType.ERROR)
                }
            }
            ArtworkButton(Lucide.drawable.lucide_ic_x, stringResource(R.string.action_close)) { close() }
        }
    }
}

@Composable
private fun ArtworkButton(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(imageVector = lucide(icon), contentDescription = label, tint = Color.White)
    }
}

private const val APPEAR_MS = 280
private const val BACKDROP_ALPHA = 0.92f
private const val DRAG_FADE = 2f
private const val DISMISS_SHARE = 0.18f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val MAX_ZOOM = 5f
private const val ENTER_SCALE = 0.85f
