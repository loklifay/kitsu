package dev.loklifay.kitsu.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density

/** The animations level, a [MotionLevel] key: "full", "minimal" or "off". */
val LocalAnimationsLevel = compositionLocalOf { "full" }

val LocalLargeControls = compositionLocalOf { false }

/** The dark variant of the app's scheme, for a screen that sits on a dark backdrop in either theme. */
val LocalDarkColorScheme = staticCompositionLocalOf { darkColorScheme() }

@Composable
fun KitsuTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    amoledMode: Boolean = false,
    accentColor: AccentColor = AccentColor.NEUTRAL,
    customAccentHue: Int = 260,
    customAccentContrast: Int = 70,
    useDynamicColor: Boolean = false,
    fontFamily: String = "system",
    uiScale: Int = 100,
    animationsLevel: String = "full",
    textScale: Int = 100,
    boldText: Boolean = false,
    highContrast: Boolean = false,
    largeControls: Boolean = false,
    content: @Composable () -> Unit,
) {
    val isDark = themeMode.isDark()

    // A fresh ColorScheme instance invalidates every MaterialTheme reader in the app.
    val context = LocalContext.current
    val colorScheme = remember(
        context,
        isDark,
        useDynamicColor,
        accentColor,
        customAccentHue,
        customAccentContrast,
        amoledMode,
        highContrast,
    ) {
        kitsuColorScheme(
            context = context,
            isDark = isDark,
            useDynamicColor = useDynamicColor,
            accentColor = accentColor,
            customAccentHue = customAccentHue,
            customAccentContrast = customAccentContrast,
            amoledMode = amoledMode,
            highContrast = highContrast,
        )
    }
    val darkScheme = if (isDark) {
        colorScheme
    } else {
        remember(
            context,
            useDynamicColor,
            accentColor,
            customAccentHue,
            customAccentContrast,
            amoledMode,
            highContrast,
        ) {
            kitsuColorScheme(
                context = context,
                isDark = true,
                useDynamicColor = useDynamicColor,
                accentColor = accentColor,
                customAccentHue = customAccentHue,
                customAccentContrast = customAccentContrast,
                amoledMode = amoledMode,
                highContrast = highContrast,
            )
        }
    }

    val resolvedFont = remember(fontFamily) { resolveFontFamily(fontFamily) }
    val typography = remember(resolvedFont, boldText) {
        val base = buildTypography(resolvedFont)
        if (boldText) base.toBold() else base
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(uiScale, textScale, baseDensity) {
        val uiScaleFactor = if (uiScale != 100) uiScale / 100f else 1f
        val fontScaleFactor = if (textScale != 100) textScale / 100f else 1f
        if (uiScaleFactor != 1f || fontScaleFactor != 1f) {
            Density(
                density = baseDensity.density * uiScaleFactor,
                fontScale = baseDensity.fontScale * fontScaleFactor,
            )
        } else {
            baseDensity
        }
    }

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalAnimationsLevel provides animationsLevel,
        LocalLargeControls provides largeControls,
        LocalDarkColorScheme provides darkScheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = KitsuShapes,
            content = content,
        )
    }
}

@Suppress("LongParameterList") // the theme's own inputs, passed through unchanged
private fun kitsuColorScheme(
    context: Context,
    isDark: Boolean,
    useDynamicColor: Boolean,
    accentColor: AccentColor,
    customAccentHue: Int,
    customAccentContrast: Int,
    amoledMode: Boolean,
    highContrast: Boolean,
): ColorScheme {
    val base = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        isDark -> buildDarkColorScheme(accentColor, customAccentHue, customAccentContrast)

        else -> buildLightColorScheme(accentColor, customAccentHue, customAccentContrast)
    }
    val amoled = if (isDark && amoledMode) base.toAmoled() else base
    return if (highContrast) amoled.toHighContrast(isDark) else amoled
}

/** Text and outlines pushed to the ends, and the accent moved until its own content reads on it. */
private fun ColorScheme.toHighContrast(isDark: Boolean): ColorScheme = withReadableAccent().highContrastSurfaces(isDark)

private fun ColorScheme.withReadableAccent(): ColorScheme = copy(primary = primary.withContrastAgainst(onPrimary))

private fun ColorScheme.highContrastSurfaces(isDark: Boolean): ColorScheme = if (isDark) {
    copy(
        onBackground = Color.White,
        onSurface = Color.White,
        onSurfaceVariant = Color(0xFFEEEEEE),
        outline = Color(0xFF888888),
        outlineVariant = Color(0xFF666666),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0A0A0A),
        surfaceContainer = Color(0xFF111111),
        surfaceContainerHigh = Color(0xFF1A1A1A),
        surfaceContainerHighest = Color(0xFF222222),
    )
} else {
    copy(
        onBackground = Color.Black,
        onSurface = Color.Black,
        onSurfaceVariant = Color(0xFF111111),
        outline = Color(0xFF555555),
        outlineVariant = Color(0xFF777777),
        surface = Color.White,
        background = Color.White,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF5F5F5),
        surfaceContainer = Color(0xFFEEEEEE),
        surfaceContainerHigh = Color(0xFFE0E0E0),
        surfaceContainerHighest = Color(0xFFD0D0D0),
    )
}

private fun Typography.toBold(): Typography {
    fun TextStyle.bolder(): TextStyle {
        val newWeight = when (fontWeight) {
            FontWeight.Thin -> FontWeight.Normal
            FontWeight.ExtraLight -> FontWeight.Medium
            FontWeight.Light -> FontWeight.Medium
            FontWeight.Normal -> FontWeight.SemiBold
            FontWeight.Medium -> FontWeight.Bold
            FontWeight.SemiBold -> FontWeight.ExtraBold
            FontWeight.Bold -> FontWeight.ExtraBold
            else -> FontWeight.Bold
        }
        return copy(fontWeight = newWeight)
    }

    return Typography(
        displayLarge = displayLarge.bolder(),
        displayMedium = displayMedium.bolder(),
        displaySmall = displaySmall.bolder(),
        headlineLarge = headlineLarge.bolder(),
        headlineMedium = headlineMedium.bolder(),
        headlineSmall = headlineSmall.bolder(),
        titleLarge = titleLarge.bolder(),
        titleMedium = titleMedium.bolder(),
        titleSmall = titleSmall.bolder(),
        bodyLarge = bodyLarge.bolder(),
        bodyMedium = bodyMedium.bolder(),
        bodySmall = bodySmall.bolder(),
        labelLarge = labelLarge.bolder(),
        labelMedium = labelMedium.bolder(),
        labelSmall = labelSmall.bolder(),
    )
}

private fun buildDarkColorScheme(accent: AccentColor, customHue: Int = 260, customContrast: Int = 70): ColorScheme {
    val custom = AccentColor.fromHue(customHue.toFloat(), customContrast)
    val primary = if (accent == AccentColor.CUSTOM) custom.second else accent.dark
    val onPrimary = contentColorOn(primary)
    return darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primary.copy(alpha = 0.15f),
        onPrimaryContainer = primary,
        secondary = primary.copy(alpha = 0.7f),
        onSecondary = onPrimary,
        secondaryContainer = primary.copy(alpha = 0.12f),
        onSecondaryContainer = primary.copy(alpha = 0.9f),
        tertiary = primary.copy(alpha = 0.5f),
        tertiaryContainer = primary.copy(alpha = 0.08f),
        onTertiaryContainer = primary.copy(alpha = 0.7f),
        background = Color(0xFF121212),
        onBackground = Color(0xFFE1E1E1),
        surface = Color(0xFF121212),
        onSurface = Color(0xFFE1E1E1),
        surfaceVariant = Color(0xFF1E1E1E),
        onSurfaceVariant = Color(0xFFCACACA),
        surfaceContainerLowest = Color(0xFF0E0E0E),
        surfaceContainerLow = Color(0xFF151515),
        surfaceContainer = Color(0xFF1A1A1A),
        surfaceContainerHigh = Color(0xFF222222),
        surfaceContainerHighest = Color(0xFF2A2A2A),
        outline = Color(0xFF3A3A3A),
        outlineVariant = Color(0xFF2A2A2A),
    )
}

private fun buildLightColorScheme(accent: AccentColor, customHue: Int = 260, customContrast: Int = 70): ColorScheme {
    val custom = AccentColor.fromHue(customHue.toFloat(), customContrast)
    val primary = if (accent == AccentColor.CUSTOM) custom.first else accent.light
    val onPrimary = contentColorOn(primary)
    return lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primary.copy(alpha = 0.1f),
        onPrimaryContainer = primary,
        secondary = primary.copy(alpha = 0.7f),
        onSecondary = onPrimary,
        secondaryContainer = Color(0xFFE8E8E8),
        onSecondaryContainer = Color(0xFF333333),
        tertiary = primary.copy(alpha = 0.5f),
        tertiaryContainer = Color(0xFFEEEEEE),
        onTertiaryContainer = Color(0xFF444444),
        background = Color(0xFFFAFAFA),
        onBackground = Color(0xFF1A1A1A),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF1A1A1A),
        surfaceVariant = Color(0xFFF0F0F0),
        onSurfaceVariant = Color(0xFF444444),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7F7F7),
        surfaceContainer = Color(0xFFF2F2F2),
        surfaceContainerHigh = Color(0xFFECECEC),
        surfaceContainerHighest = Color(0xFFE6E6E6),
        outline = Color(0xFFD0D0D0),
        outlineVariant = Color(0xFFE0E0E0),
    )
}

private fun ColorScheme.toAmoled(): ColorScheme = copy(
    background = AmoledBlack,
    surface = AmoledBlack,
    surfaceVariant = AmoledSurfaceVariant,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = AmoledSurface,
    surfaceContainer = AmoledSurfaceContainer,
    surfaceContainerHigh = AmoledSurfaceContainerHigh,
    surfaceContainerHighest = Color(0xFF1A1A1A),
)
