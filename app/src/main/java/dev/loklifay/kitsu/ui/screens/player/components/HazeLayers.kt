package dev.loklifay.kitsu.ui.screens.player.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.core.graphics.scale
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import dev.loklifay.kitsu.util.KitsuLog
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Drawn at a [HAZE_DOWNSCALE]th of the size into an offscreen layer and stretched over the bounds.
 * The player redraws every vsync but the haze changes 30 times a second; the layer reruns the shader only then.
 */
@Composable
internal fun HazeCanvas(modifier: Modifier = Modifier, draw: DrawScope.() -> Unit) {
    Box(modifier) {
        Spacer(
            Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val width = constraints.maxWidth
                    val height = constraints.maxHeight
                    val placeable = measurable.measure(
                        Constraints.fixed(
                            ceil(width / HAZE_DOWNSCALE).toInt().coerceAtLeast(1),
                            ceil(height / HAZE_DOWNSCALE).toInt().coerceAtLeast(1),
                        ),
                    )
                    layout(width, height) {
                        placeable.placeWithLayer(0, 0) {
                            scaleX = HAZE_DOWNSCALE
                            scaleY = HAZE_DOWNSCALE
                            transformOrigin = TransformOrigin(0f, 0f)
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                    }
                }
                .drawBehind(draw),
        )
    }
}

private const val HAZE_DOWNSCALE = 3f

internal sealed interface HazeCover<out T : Any> {
    data object Loading : HazeCover<Nothing>
    data object Missing : HazeCover<Nothing>
    class Ready<T : Any>(val value: T) : HazeCover<T>
}

/** Held at the previous result while the next one loads. */
@Composable
internal fun <T : Any> rememberHazeCover(artworkUri: String?, load: suspend (String) -> T?): HazeCover<T> {
    val currentLoad by rememberUpdatedState(load)
    val cover by produceState<HazeCover<T>>(initialValue = HazeCover.Loading, artworkUri) {
        value = artworkUri?.let { currentLoad(it) }?.let { HazeCover.Ready(it) } ?: HazeCover.Missing
    }
    return cover
}

/** Cover haze faded over the soft haze of [fallbackColors] on one [motion] clock. The first answer shows at once. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun <T : Any> CoverOverSoftHaze(
    cover: HazeCover<T>,
    fallbackColors: List<Color>,
    motion: () -> AmbientMotion,
    modifier: Modifier = Modifier,
    drawCover: @Composable (shown: T, modifier: Modifier) -> Unit,
) {
    var shown by remember { mutableStateOf<T?>(null) }
    var answered by remember { mutableStateOf(false) }
    val visibility = remember { Animatable(0f) }
    LaunchedEffect(cover) {
        val target = when (cover) {
            HazeCover.Loading -> return@LaunchedEffect

            HazeCover.Missing -> 0f

            is HazeCover.Ready -> {
                shown = cover.value
                1f
            }
        }
        if (answered) {
            visibility.animateTo(target, tween(COVER_FADE_MS))
        } else {
            answered = true
            visibility.snapTo(target)
        }
    }
    val softVisible by remember { derivedStateOf { visibility.value < 1f } }
    val coverVisible by remember { derivedStateOf { visibility.value > 0f } }

    Box(modifier) {
        if (softVisible) SoftHaze(fallbackColors, motion, Modifier.fillMaxSize())
        val current = shown
        if (current != null && coverVisible) {
            drawCover(current, Modifier.fillMaxSize().graphicsLayer { alpha = visibility.value })
        }
    }
}

private const val COVER_FADE_MS = 900

@Stable
internal class HazeCrossfade<T : Any>(initial: T) {
    var previous: T by mutableStateOf(initial)
        private set
    var current: T by mutableStateOf(initial)
        private set
    private val progress = Animatable(1f)

    /** 0 shows [previous], 1 [current]; read in the draw phase. */
    val mix: Float get() = progress.value

    suspend fun fadeTo(next: T, fadeMillis: Int) {
        if (next === current) return
        // Mid-fade the picture showing more stays as the outgoing one, so a quick skip jumps at most halfway.
        if (progress.value >= HALFWAY) previous = current
        current = next
        progress.snapTo(0f)
        progress.animateTo(1f, tween(fadeMillis))
    }

    private companion object {
        const val HALFWAY = 0.5f
    }
}

@Composable
internal fun <T : Any> rememberHazeCrossfade(target: T, fadeMillis: Int): HazeCrossfade<T> {
    val crossfade = remember { HazeCrossfade(target) }
    LaunchedEffect(target) { crossfade.fadeTo(target, fadeMillis) }
    return crossfade
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun Bitmap.toTextureShader(): BitmapShader =
    BitmapShader(this, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply {
        filterMode = BitmapShader.FILTER_MODE_LINEAR
    }

@Suppress("TooGenericExceptionCaught") // a cover that will not decode leaves the soft haze, not a crash
internal suspend fun loadHazeCover(context: Context, uri: String, size: Int): Bitmap? = try {
    val request = ImageRequest.Builder(context)
        .data(uri)
        .size(Size(size, size))
        .allowHardware(false)
        .build()
    val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image
    image?.let { withContext(Dispatchers.Default) { it.toBitmap().scale(size, size) } }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    KitsuLog.w(TAG, "No haze texture for $uri", e)
    null
}

internal suspend fun Bitmap.toHazeTexture(size: Int, blurPasses: Int): Bitmap = withContext(Dispatchers.Default) {
    val square = scale(size, size)
    var pixels = IntArray(size * size)
    square.getPixels(pixels, 0, size, 0, 0, size, size)
    repeat(blurPasses) {
        pixels = boxBlur(pixels, size, size, TEXTURE_BLUR_RADIUS)
    }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

/** Separable box-blur pass over packed ARGB [pixels]; edges reflect like the shader's mirrored tiling. */
@Suppress("MagicNumber") // channel shifts of a packed ARGB int
internal fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
    fun mirror(index: Int, size: Int): Int = when {
        index < 0 -> -index - 1
        index >= size -> 2 * size - index - 1
        else -> index
    }.coerceIn(0, size - 1)

    fun pass(source: IntArray, horizontal: Boolean): IntArray {
        val target = IntArray(source.size)
        val span = radius * 2 + 1
        for (y in 0 until height) {
            for (x in 0 until width) {
                var red = 0
                var green = 0
                var blue = 0
                for (offset in -radius..radius) {
                    val sx = if (horizontal) mirror(x + offset, width) else x
                    val sy = if (horizontal) y else mirror(y + offset, height)
                    val color = source[sy * width + sx]
                    red += color shr 16 and 0xFF
                    green += color shr 8 and 0xFF
                    blue += color and 0xFF
                }
                target[y * width + x] =
                    (0xFF shl 24) or ((red / span) shl 16) or ((green / span) shl 8) or (blue / span)
            }
        }
        return target
    }
    return pass(pass(pixels, horizontal = true), horizontal = false)
}

private const val TEXTURE_BLUR_RADIUS = 2
private const val TAG = "HazeLayers"
