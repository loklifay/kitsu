package dev.loklifay.kitsu.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import dev.loklifay.kitsu.R

enum class AccentColor(val light: Color, val dark: Color, @param:StringRes val labelResId: Int) {
    NEUTRAL(Color.Black, Color.White, R.string.color_neutral),
    RED(Color(0xFFD32F2F), Color(0xFFEF5350), R.string.color_red),
    PINK(Color(0xFFC2185B), Color(0xFFEC407A), R.string.color_pink),
    PURPLE(Color(0xFF7B1FA2), Color(0xFFAB47BC), R.string.color_purple),
    BLUE(Color(0xFF1565C0), Color(0xFF42A5F5), R.string.color_blue),
    CYAN(Color(0xFF00838F), Color(0xFF26C6DA), R.string.color_cyan),
    TEAL(Color(0xFF00695C), Color(0xFF26A69A), R.string.color_teal),
    GREEN(Color(0xFF2E7D32), Color(0xFF66BB6A), R.string.color_green),
    LIME(Color(0xFF558B2F), Color(0xFF9CCC65), R.string.color_lime),
    YELLOW(Color(0xFFF9A825), Color(0xFFFFEE58), R.string.color_yellow),
    AMBER(Color(0xFFFF8F00), Color(0xFFFFCA28), R.string.color_amber),
    ORANGE(Color(0xFFEF6C00), Color(0xFFFF7043), R.string.color_orange),
    BROWN(Color(0xFF4E342E), Color(0xFF8D6E63), R.string.color_brown),
    BLUE_GREY(Color(0xFF37474F), Color(0xFF78909C), R.string.color_blue_grey),
    CUSTOM(Color(0xFF6200EE), Color(0xFFBB86FC), R.string.color_custom),
    ;

    val key: String get() = name.lowercase()

    companion object {
        /** Retired swatches map to their nearest neighbour. */
        private val RETIRED = mapOf("deep_purple" to PURPLE, "light_blue" to BLUE)

        fun fromKey(key: String): AccentColor = entries.firstOrNull { it.key == key } ?: RETIRED[key] ?: NEUTRAL

        /** Light and dark colours from a hue (0-360) and a contrast (0-100) that sets saturation. */
        fun fromHue(hue: Float, contrast: Int = 70): Pair<Color, Color> {
            val saturation = (contrast / PERCENT).coerceIn(MIN_SATURATION, 1f)
            // Color.hsl throws outside 0..360; a stored hue is clamped on read, this guards the rest.
            val safeHue = hue.coerceIn(0f, FULL_TURN)
            val light = Color.hsl(safeHue, saturation, LIGHT_LIGHTNESS)
            val darkSaturation = (saturation * DARK_SATURATION_FACTOR).coerceIn(MIN_SATURATION, 1f)
            val dark = Color.hsl(safeHue, darkSaturation, DARK_LIGHTNESS)
            return light to dark
        }

        private const val PERCENT = 100f
        private const val FULL_TURN = 360f

        /** Keeps a trace of colour at contrast 0. */
        private const val MIN_SATURATION = 0.1f
        private const val LIGHT_LIGHTNESS = 0.4f
        private const val DARK_LIGHTNESS = 0.65f

        /** Dark themes need a slightly calmer accent at the same nominal contrast. */
        private const val DARK_SATURATION_FACTOR = 0.85f
    }
}
