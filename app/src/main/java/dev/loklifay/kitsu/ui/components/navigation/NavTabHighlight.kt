package dev.loklifay.kitsu.ui.components.navigation

enum class NavTabHighlight {
    /** The icon and its label brighten to the accent; nothing is drawn behind them. */
    BRIGHTNESS,

    /** The same, over a tinted pill. */
    PILL,
    ;

    companion object {
        fun fromKey(key: String): NavTabHighlight = if (key == PILL_KEY) PILL else BRIGHTNESS

        const val BRIGHTNESS_KEY = "brightness"
        const val PILL_KEY = "pill"
    }
}
