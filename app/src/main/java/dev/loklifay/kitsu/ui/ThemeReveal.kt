package dev.loklifay.kitsu.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import kotlin.math.hypot

/**
 * A theme change that spreads as a circle from [origin]: the window is copied, the change applied under the
 * copy, and the copy cut away outward (like the web page's view transition).
 */
@Stable
class ThemeReveal(private val window: Window) {

    internal var snapshot by mutableStateOf<ImageBitmap?>(null)
        private set
    internal var origin by mutableStateOf(Offset.Zero)
        private set

    /**
     * Runs [change] behind the reveal. [origin] is in window coordinates.
     * Without an origin, or if the window cannot be copied, the change applies at once.
     */
    fun change(origin: Offset?, change: () -> Unit) {
        val decor = window.decorView
        val laidOut = decor.width > 0 && decor.height > 0
        // A change during a reveal applies at once; the window copy would be a half-drawn frame.
        if (origin == null || snapshot != null || !laidOut) {
            change()
            return
        }
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        // PixelCopy captures shaders and hardware layers, which a software-canvas redraw of the view tree loses.
        PixelCopy.request(window, bitmap, { result ->
            if (result == PixelCopy.SUCCESS) {
                this.origin = origin
                snapshot = bitmap.asImageBitmap()
            } else {
                KitsuLog.w(
                    TAG,
                    "Could not copy the window for the theme reveal: $result",
                    category = ErrorCategory.GENERAL,
                )
            }
            change()
        }, Handler(Looper.getMainLooper()))
    }

    internal fun finish() {
        snapshot = null
    }

    private companion object {
        const val TAG = "ThemeReveal"
    }
}

/** Provided by `MainActivity`; null in a window with no reveal, where a change just happens. */
val LocalThemeReveal = staticCompositionLocalOf<ThemeReveal?> { null }

/** The old frame over the new theme, with a hole that grows from the origin until nothing of it is left. */
@Composable
fun ThemeRevealOverlay(reveal: ThemeReveal, animate: Boolean, modifier: Modifier = Modifier) {
    val snapshot = reveal.snapshot ?: return
    val radius = remember(snapshot) { Animatable(0f) }
    LaunchedEffect(snapshot) {
        if (animate) {
            radius.animateTo(1f, tween(REVEAL_MS, easing = REVEAL_EASING))
        }
        reveal.finish()
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        val origin = reveal.origin
        // Far enough to cover the corner furthest from the origin.
        val reach = maxOf(
            hypot(origin.x, origin.y),
            hypot(size.width - origin.x, origin.y),
            hypot(origin.x, size.height - origin.y),
            hypot(size.width - origin.x, size.height - origin.y),
        )
        val hole = Path().apply {
            addOval(Rect(origin, reach * radius.value))
        }
        clipPath(hole, clipOp = ClipOp.Difference) {
            drawImage(snapshot)
        }
    }
}

/** Near-linear with a soft stop; a front-loaded easing leaves the circle crawling to the corner. */
private val REVEAL_EASING = CubicBezierEasing(0.3f, 0.1f, 0.2f, 1f)
private const val REVEAL_MS = 420
