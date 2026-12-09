package dev.loklifay.kitsu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoundEffectOnInteraction
import dev.loklifay.kitsu.data.datastore.AccessibilityPreferences
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.data.datastore.ThemePreferences
import dev.loklifay.kitsu.ui.theme.AccentColor
import dev.loklifay.kitsu.ui.theme.KitsuTheme
import dev.loklifay.kitsu.ui.theme.ThemeMode

val ThemePreferences.mode: ThemeMode
    get() = when (themeMode) {
        "light" -> ThemeMode.LIGHT
        "dark" -> ThemeMode.DARK
        else -> ThemeMode.SYSTEM
    }

/** [KitsuTheme] as the user set it up; every activity draws in it, so none falls back to defaults. */
@Composable
fun PreferredKitsuTheme(
    theme: ThemePreferences,
    appearance: AppearancePreferences,
    accessibility: AccessibilityPreferences,
    content: @Composable () -> Unit,
) {
    KitsuTheme(
        themeMode = theme.mode,
        amoledMode = theme.amoledMode,
        accentColor = AccentColor.fromKey(theme.accentColor),
        customAccentHue = theme.customAccentHue,
        customAccentContrast = theme.customAccentContrast,
        useDynamicColor = theme.dynamicColor,
        fontFamily = appearance.fontFamily,
        uiScale = appearance.uiScale,
        animationsLevel = appearance.animationsLevel,
        textScale = accessibility.textScale,
        boldText = accessibility.boldText,
        highContrast = accessibility.highContrast,
        largeControls = accessibility.largeControls,
    ) {
        SilentInteractions(content)
    }
}

/** Compose clicks on every tap and focus move, and a music player must not click over playback. */
@Composable
private fun SilentInteractions(content: @Composable () -> Unit) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.isSoundEffectsEnabled = false
        onDispose {}
    }
    SoundEffectOnInteraction(enabled = false, content = content)
}
