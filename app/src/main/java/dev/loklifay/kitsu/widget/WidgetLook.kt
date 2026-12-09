package dev.loklifay.kitsu.widget

import androidx.compose.ui.graphics.toArgb
import dev.loklifay.kitsu.data.datastore.ThemePreferences
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.theme.AccentColor

/**
 * The accent the widgets draw with, or null for the launcher's dynamic colour. [dynamicAvailable] is
 * Android 12+; a cover without colours falls back to the app's.
 */
fun widgetAccentOf(
    source: WidgetColorSource,
    theme: ThemePreferences,
    artwork: ArtworkColors?,
    dynamicAvailable: Boolean,
): WidgetAccent? {
    val app = appAccent(theme, dynamicAvailable)
    return when (source) {
        WidgetColorSource.SYSTEM -> if (dynamicAvailable) null else app

        WidgetColorSource.ARTWORK -> artwork?.takeUnless { it.isDefault }?.primary?.toArgb()
            ?.let { WidgetAccent(it, it) } ?: app

        WidgetColorSource.APP -> app
    }
}

/** The app's own accent as its light and dark schemes use it; Material You is the launcher's colour. */
private fun appAccent(theme: ThemePreferences, dynamicAvailable: Boolean): WidgetAccent? {
    if (theme.dynamicColor && dynamicAvailable) return null
    val accent = AccentColor.fromKey(theme.accentColor)
    val (light, dark) = if (accent == AccentColor.CUSTOM) {
        AccentColor.fromHue(theme.customAccentHue.toFloat(), theme.customAccentContrast)
    } else {
        accent.light to accent.dark
    }
    return WidgetAccent(day = light.toArgb(), night = dark.toArgb())
}
