package dev.loklifay.kitsu.ui.screens.player.components

import android.content.Context
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion

private const val BLUR_OVERSCAN = 1.08f
private const val VIVID_SCRIM_SHARE = 0.5f

private fun artworkRequest(context: Context, uri: String, size: Size): ImageRequest =
    ImageRequest.Builder(context).data(uri).size(size).build()

/** Held at the previous URI until the new bitmap has decoded. [size] must match the drawn size to hit the cache. */
@Composable
private fun rememberDecodedArtworkUri(artworkUri: String?, size: Size): String? {
    val context = LocalContext.current
    val imageLoader = remember(context) { SingletonImageLoader.get(context) }
    var displayed by remember { mutableStateOf(artworkUri) }

    LaunchedEffect(artworkUri, size) {
        val decoded = artworkUri != null &&
            imageLoader.execute(artworkRequest(context, artworkUri, size)) is SuccessResult
        // A cover that will not decode falls through to the gradient instead of keeping the previous track's art.
        displayed = if (decoded) artworkUri else null
    }
    return displayed
}

/** Blurred art or the ambient haze under a scrim; [haze] is ignored below [ambientBackgroundSupported]. */
@Composable
fun PlayerBackground(
    artworkUri: String?,
    artworkColors: ArtworkColors,
    modifier: Modifier = Modifier,
    blurAmount: Int = 50,
    brightness: Int = 50,
    blurQuality: String = "medium",
    haze: HazeStyle? = null,
    isPlaying: Boolean = false,
    stillAmbient: Boolean = false,
    bassLevel: (() -> Float)? = null,
    ambientPace: Float = 1f,
) {
    // Hazes that move the cover itself take half the scrim.
    val scrimShare = if (haze == HazeStyle.VIVID || haze == HazeStyle.PULSE) VIVID_SCRIM_SHARE else 1f
    val overlayAlpha = (1f - brightness / 100f) * 0.85f * scrimShare
    val scrim = Modifier
        .fillMaxSize()
        .drawWithContent {
            drawContent()
            drawRect(Color.Black.copy(alpha = overlayAlpha))
        }

    val drawsHaze = haze != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    Box(modifier = modifier.fillMaxSize()) {
        // Opaque base: alpha artwork and the mid-crossfade dip would show the app UI through the player.
        // The hazes are opaque themselves and skip it to save a full-screen pass.
        if (!drawsHaze) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(artworkColors.gradientStart, artworkColors.gradientEnd),
                        ),
                    ),
            )
        }

        if (haze == HazeStyle.PULSE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PulseHaze(
                artworkUri = artworkUri,
                fallbackColors = artworkColors.ambient,
                isPlaying = isPlaying,
                still = stillAmbient,
                bassLevel = bassLevel,
                modifier = scrim,
                pace = ambientPace,
            )
        } else if (haze == HazeStyle.VIVID && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            VividHaze(
                artworkUri = artworkUri,
                fallbackColors = artworkColors.ambient,
                isPlaying = isPlaying,
                still = stillAmbient,
                bassLevel = bassLevel,
                modifier = scrim,
                pace = ambientPace,
            )
        } else if (haze == HazeStyle.SOFT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AmbientHaze(
                colors = artworkColors.ambient,
                isPlaying = isPlaying,
                still = stillAmbient,
                bassLevel = bassLevel,
                modifier = scrim,
                pace = ambientPace,
            )
        } else {
            BlurredArtwork(
                artworkUri = artworkUri,
                artworkColors = artworkColors,
                blurAmount = blurAmount,
                blurQuality = blurQuality,
                modifier = scrim,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.2f),
                        ),
                        startY = 0f,
                        endY = Float.POSITIVE_INFINITY,
                    ),
                ),
        )
    }
}

@Composable
private fun BlurredArtwork(
    artworkUri: String?,
    artworkColors: ArtworkColors,
    blurAmount: Int,
    blurQuality: String,
    modifier: Modifier = Modifier,
) {
    val blurDp = (blurAmount / 100f * 100f).dp

    // The art is blurred, so a smaller decode looks the same and is cheaper.
    val targetSize = when (blurQuality) {
        "low" -> 64
        "medium" -> 128
        "high" -> 256
        else -> 128
    }

    val context = LocalContext.current
    val requestSize = remember(targetSize) { Size(targetSize, targetSize) }
    val displayedUri = rememberDecodedArtworkUri(artworkUri, requestSize)

    // The blur runs each time its layer is drawn; in an offscreen layer it runs only when the art changes
    // (15 ms of GPU a frame on a S25 Ultra otherwise).
    Crossfade(
        targetState = displayedUri,
        animationSpec = if (currentMotion() == MotionLevel.OFF) snap() else tween(800),
        label = "player_bg_crossfade",
        modifier = modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) { uri ->
        if (uri != null) {
            AsyncImage(
                model = artworkRequest(context, uri, requestSize),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    // Overscan so the blur's soft edge falls outside the visible area.
                    .graphicsLayer {
                        scaleX = BLUR_OVERSCAN
                        scaleY = BLUR_OVERSCAN
                    }
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurAmount > 0) {
                            Modifier.blur(blurDp)
                        } else {
                            Modifier
                        },
                    ),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                artworkColors.gradientStart,
                                artworkColors.gradientEnd,
                            ),
                        ),
                    ),
            )
        }
    }
}

private const val PARALLAX_SHIFT = 0.05f
private const val PARALLAX_OVERSCAN = 1f + 2 * PARALLAX_SHIFT

/** With no separate cover the backdrop drifts with [swipeProgress], read in the draw phase. */
@Composable
fun FullscreenArtworkBackground(
    artworkUri: String?,
    artworkColors: ArtworkColors,
    modifier: Modifier = Modifier,
    brightness: Int = 50,
    swipeProgress: () -> Float = { 0f },
) {
    val overlayAlpha = (1f - brightness / 100f) * 0.65f

    val context = LocalContext.current
    val screenSize = LocalWindowInfo.current.containerSize
    val requestSize = remember(screenSize) { Size(screenSize.width, screenSize.height) }
    val displayedUri = rememberDecodedArtworkUri(artworkUri, requestSize)

    Box(modifier = modifier.fillMaxSize()) {
        // Same opaque base as PlayerBackground.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(artworkColors.gradientStart, artworkColors.gradientEnd),
                    ),
                ),
        )

        Crossfade(
            targetState = displayedUri,
            animationSpec = tween(500),
            label = "fullscreen_art_crossfade",
        ) { uri ->
            if (uri != null) {
                AsyncImage(
                    model = artworkRequest(context, uri, requestSize),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = PARALLAX_OVERSCAN
                            scaleY = PARALLAX_OVERSCAN
                            translationX = swipeProgress().coerceIn(-1f, 1f) * size.width * PARALLAX_SHIFT
                        },
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(artworkColors.gradientStart, artworkColors.gradientEnd),
                            ),
                        ),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.28f to Color.Transparent,
                            0.55f to Color.Black.copy(alpha = 0.25f),
                            1f to Color.Black.copy(alpha = 0.85f),
                        ),
                    ),
                ),
        )

        if (overlayAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = overlayAlpha)),
            )
        }
    }
}
