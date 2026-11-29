package dev.loklifay.kitsu.domain.model

/**
 * How the sound reaches the output: [PROCESSING] runs the app's DSP, [PURE] passes the decoder's float output
 * on untouched, [BATTERY] uses Media3 audio offload, which the app's processing cannot reach.
 */
enum class OutputMode(val key: String) {
    PROCESSING("processing"),
    PURE("pure"),
    BATTERY("battery"),
    ;

    /** Only this mode runs the app's DSP, the platform engines and the spectrum. */
    val processes: Boolean
        get() = this == PROCESSING

    companion object {
        fun fromKey(key: String?): OutputMode = entries.firstOrNull { it.key == key } ?: PROCESSING
    }
}

/**
 * What the active output asks of playback beyond its effects. [replayGainMode] and [processingOutput]
 * null follow the playback settings.
 */
data class OutputPolicy(
    val mode: OutputMode = OutputMode.PROCESSING,
    val replayGainMode: ReplayGainMode? = null,
    val allowsCrossfade: Boolean = true,
    val processingOutput: ProcessingOutput? = null,
) {
    /** Offload feeds one hardware stream; a second player fading in beside it has nowhere to go. */
    val crossfades: Boolean
        get() = allowsCrossfade && mode != OutputMode.BATTERY

    fun processingOutput(setting: ProcessingOutput): ProcessingOutput = processingOutput ?: setting

    /** The settings' preamp and untagged level stay; only the mode is the output's own. */
    fun replayGain(settings: ReplayGainSettings): ReplayGainSettings =
        replayGainMode?.let { settings.copy(mode = it) } ?: settings

    companion object {
        /** A stored override key; blank or unknown follows the settings. */
        fun replayGainOverride(key: String?): ReplayGainMode? = ReplayGainMode.entries.firstOrNull { it.key == key }

        /** A stored override key; blank or unknown follows the settings. */
        fun processingOutputOverride(key: String?): ProcessingOutput? =
            ProcessingOutput.entries.firstOrNull { it.key == key }
    }
}
