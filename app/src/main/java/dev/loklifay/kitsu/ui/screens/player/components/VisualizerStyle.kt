package dev.loklifay.kitsu.ui.screens.player.components

/** [OFF] draws nothing and never starts the audio capture. */
enum class VisualizerStyle(val key: String) {
    OFF("off"),
    BARS("bars"),
    MIRRORED("mirrored"),
    WAVE("wave"),
    CIRCULAR("circular"),
    BLOB("blob"),
    ;

    companion object {
        fun fromKey(key: String): VisualizerStyle = entries.firstOrNull { it.key == key } ?: OFF
    }
}

/** For surfaces with their own switch, where [OFF] only means no shape was picked. */
fun VisualizerStyle.orBars(): VisualizerStyle = if (this == VisualizerStyle.OFF) VisualizerStyle.BARS else this
