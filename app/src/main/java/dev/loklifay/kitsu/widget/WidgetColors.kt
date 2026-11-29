package dev.loklifay.kitsu.widget

import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider

/** How the widgets are drawn, from "Appearance → Widgets"; [key] is stored, so never rename it. */
enum class WidgetTheme(val key: String) {
    DARK("dark"),
    LIGHT("light"),

    /** Light by day, dark by night, following the launcher. */
    AUTO("auto"),
    ;

    companion object {
        fun fromKey(key: String?): WidgetTheme = entries.firstOrNull { it.key == key } ?: DARK
    }
}

/** Where the widgets take their accent from; [key] is stored, so never rename it. */
enum class WidgetColorSource(val key: String) {
    APP("app"),
    ARTWORK("artwork"),

    /** The launcher's Material You accent, from Android 12; the app's own colour before it. */
    SYSTEM("system"),
    ;

    companion object {
        fun fromKey(key: String?): WidgetColorSource = entries.firstOrNull { it.key == key } ?: APP
    }
}

/** An accent as a pair for day and night, in ARGB; null means the launcher's dynamic colour. */
data class WidgetAccent(val day: Int, val night: Int)

/**
 * The colours one widget draws with, built per composition from the stored look and read through
 * [LocalWidgetPalette].
 */
class WidgetPalette(theme: WidgetTheme, stored: WidgetAccent?) {
    private val dayDark = theme == WidgetTheme.DARK
    private val nightDark = theme != WidgetTheme.LIGHT

    private fun pick(dark: Color, light: Color) = ColorProvider(
        day = if (dayDark) dark else light,
        night = if (nightDark) dark else light,
    )

    /**
     * [transparencyPercent] fades the background out: 0 keeps it as designed, 100 leaves only the
     * content over the wallpaper.
     */
    fun background(transparencyPercent: Int): ColorProvider {
        val remaining = 1f - transparencyPercent.coerceIn(0, PERCENT) / PERCENT.toFloat()
        val day = if (dayDark) DARK_BACKGROUND_DAY else LIGHT_BACKGROUND
        val night = if (nightDark) DARK_BACKGROUND_NIGHT else LIGHT_BACKGROUND
        return ColorProvider(
            day = day.copy(alpha = day.alpha * remaining),
            night = night.copy(alpha = night.alpha * remaining),
        )
    }

    val onBackground = pick(Color.White, LIGHT_TEXT)
    val onBackgroundSecondary = pick(Color(0xB4FFFFFF), Color(0x99000000))
    private val onBackgroundInactive = pick(Color(0x66FFFFFF), Color(0x55000000))

    /** Plain glyphs are drawn white in their files, so a light widget tints them dark. */
    val icon = onBackground

    /** Shuffle and repeat are lit while the mode is on and faded while it is off, as on the player. */
    fun modeIcon(active: Boolean): ColorProvider = if (active) onBackground else onBackgroundInactive

    // The resource overload is restricted in Glance 1.1, yet it is the one the host resolves at draw time,
    // so the accent follows a new wallpaper without a republish.
    @SuppressLint("RestrictedApi")
    val accent: ColorProvider = when {
        stored != null -> ColorProvider(day = Color(stored.day), night = Color(stored.night))
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> ColorProvider(android.R.color.system_accent1_400)
        else -> ColorProvider(day = DEFAULT_ACCENT_DAY, night = DEFAULT_ACCENT_NIGHT)
    }

    /** What stands on [accent]: a pale accent (the neutral one is white at night) needs a dark glyph. */
    val onAccent: ColorProvider = when {
        stored != null -> ColorProvider(day = contrastOn(Color(stored.day)), night = contrastOn(Color(stored.night)))
        else -> ColorProvider(day = Color.White, night = Color.White)
    }

    val buttonBackground = pick(Color(0x33FFFFFF), Color(0x1A000000))
    val progressTrack = buttonBackground
    val progressIndicator = accent

    companion object {
        val DEFAULT = WidgetPalette(WidgetTheme.DARK, null)
    }
}

val LocalWidgetPalette = staticCompositionLocalOf { WidgetPalette.DEFAULT }

@Composable
internal fun ProvideWidgetPalette(state: WidgetPlaybackState, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalWidgetPalette provides WidgetPalette(state.theme, state.accent), content = content)
}

object WidgetColors {
    @Composable
    fun background(transparencyPercent: Int): ColorProvider = LocalWidgetPalette.current.background(transparencyPercent)

    val onBackground: ColorProvider @Composable get() = LocalWidgetPalette.current.onBackground
    val onBackgroundSecondary: ColorProvider @Composable get() = LocalWidgetPalette.current.onBackgroundSecondary
    val icon: ColorProvider @Composable get() = LocalWidgetPalette.current.icon

    @Composable
    fun modeIcon(active: Boolean): ColorProvider = LocalWidgetPalette.current.modeIcon(active)

    val accent: ColorProvider @Composable get() = LocalWidgetPalette.current.accent
    val onAccent: ColorProvider @Composable get() = LocalWidgetPalette.current.onAccent
    val buttonBackground: ColorProvider @Composable get() = LocalWidgetPalette.current.buttonBackground
    val progressTrack: ColorProvider @Composable get() = LocalWidgetPalette.current.progressTrack
    val progressIndicator: ColorProvider @Composable get() = LocalWidgetPalette.current.progressIndicator
}

private fun contrastOn(color: Color): Color = if (color.luminance() > HALF) Color.Black else Color.White

private const val PERCENT = 100
private const val HALF = 0.5f
private val DARK_BACKGROUND_DAY = Color(0xC81E1E23)
private val DARK_BACKGROUND_NIGHT = Color(0xDC0F0F14)
private val LIGHT_BACKGROUND = Color(0xEBF7F7FA)
private val LIGHT_TEXT = Color(0xFF16161A)
private val DEFAULT_ACCENT_DAY = Color(0xFF8264FF)
private val DEFAULT_ACCENT_NIGHT = Color(0xFFA082FF)
