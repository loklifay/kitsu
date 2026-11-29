package dev.loklifay.kitsu.ui

import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.util.WeakHashMap

/**
 * Keeps the activity's window awake while composed. Holders are counted per window, so one leaving
 * (the AOD closing) does not clear the flag for another (the keep-screen-on setting).
 */
@Composable
fun KeepScreenOn() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        ScreenOnHolds.acquire(window)
        onDispose { ScreenOnHolds.release(window) }
    }
}

/** Main thread only, like every composition effect that calls it. */
private object ScreenOnHolds {
    private val counts = WeakHashMap<Window, Int>()

    fun acquire(window: Window) {
        val count = (counts[window] ?: 0) + 1
        counts[window] = count
        if (count == 1) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun release(window: Window) {
        val count = (counts[window] ?: 1) - 1
        if (count > 0) {
            counts[window] = count
        } else {
            counts.remove(window)
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
