package dev.loklifay.kitsu.ui.screens.library.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import dev.loklifay.kitsu.ui.components.common.lucide

/**
 * A round stand-in for a missing picture: initials or [icon] on a colour derived from the name,
 * so the same artist or genre looks the same everywhere.
 */
@Composable
fun NameAvatar(name: String, size: Dp, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < DARK_SURFACE_LUMINANCE
    val (container, content) = remember(name, dark) { nameColors(name, dark) }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = lucide(icon),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(size / 2),
            )
        } else {
            Text(
                text = initialsOf(name),
                color = content,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * INITIALS_SHARE).sp,
                maxLines = 1,
            )
        }
    }
}

/** Up to two letters: the first of the first two words, or the first two of a single word. */
fun initialsOf(name: String): String {
    val words = name.split(' ', '-', '_', '.').filter { word -> word.any(Char::isLetterOrDigit) }
    return when {
        words.isEmpty() -> "#"
        words.size == 1 -> words.first().filter(Char::isLetterOrDigit).take(1).uppercase()
        else -> words.take(2).joinToString("") { word -> word.first { it.isLetterOrDigit() }.uppercase() }
    }
}

/** A tonal container and its content colour, the hue fixed by the name's hash. */
private fun nameColors(name: String, dark: Boolean): Pair<Color, Color> {
    val hue = Math.floorMod(name.lowercase().hashCode(), HUES) * (FULL_TURN / HUES)
    return if (dark) {
        Color.hsl(hue, CONTAINER_SATURATION, DARK_CONTAINER_LIGHTNESS) to
            Color.hsl(hue, CONTENT_SATURATION, DARK_CONTENT_LIGHTNESS)
    } else {
        Color.hsl(hue, CONTAINER_SATURATION, LIGHT_CONTAINER_LIGHTNESS) to
            Color.hsl(hue, CONTENT_SATURATION, LIGHT_CONTENT_LIGHTNESS)
    }
}

private const val HUES = 24
private const val FULL_TURN = 360f
private const val CONTAINER_SATURATION = 0.45f
private const val CONTENT_SATURATION = 0.6f
private const val DARK_CONTAINER_LIGHTNESS = 0.28f
private const val DARK_CONTENT_LIGHTNESS = 0.85f
private const val LIGHT_CONTAINER_LIGHTNESS = 0.86f
private const val LIGHT_CONTENT_LIGHTNESS = 0.3f
private const val DARK_SURFACE_LUMINANCE = 0.5f
private const val INITIALS_SHARE = 0.36f
