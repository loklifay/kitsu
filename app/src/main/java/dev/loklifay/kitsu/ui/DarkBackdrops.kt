package dev.loklifay.kitsu.ui

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How many composed screens draw a dark backdrop in any theme and need light system-bar icons.
 * A count, not a flag: the player's exit overlaps the lyrics screen entering.
 */
@Stable
class DarkBackdrops {
    var count by mutableIntStateOf(0)
        private set

    internal fun enter() {
        count++
    }

    internal fun leave() {
        count--
    }
}

val LocalDarkBackdrops = staticCompositionLocalOf { DarkBackdrops() }

@Composable
fun DarkBackdropSystemBars() {
    val backdrops = LocalDarkBackdrops.current
    DisposableEffect(backdrops) {
        backdrops.enter()
        onDispose { backdrops.leave() }
    }
}

/**
 * Goes through [enableEdgeToEdge] because below API 29 it also paints the navigation scrim,
 * which the startup call picks from the system theme.
 */
@Composable
fun SystemBarsAppearance(activity: ComponentActivity, darkTheme: Boolean, backdrops: DarkBackdrops) {
    val lightIcons = darkTheme || backdrops.count > 0
    LaunchedEffect(activity, lightIcons) {
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { lightIcons },
            navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { lightIcons },
        )
    }
}

/** The scrims [enableEdgeToEdge] uses by default; its own constants are not public API. */
private const val LIGHT_SCRIM = 0xE6FFFFFF.toInt()
private const val DARK_SCRIM = 0x801B1B1B.toInt()
