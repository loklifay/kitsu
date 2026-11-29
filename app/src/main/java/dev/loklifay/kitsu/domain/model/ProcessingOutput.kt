package dev.loklifay.kitsu.domain.model

/**
 * What the app's processing hands the AudioTrack. [FLOAT] leaves the rounding to the mixer; the 16-bit choices
 * round here under TPDF dither, which pays off only where the mixer passes 16 bits at unity gain.
 */
enum class ProcessingOutput(val key: String) {
    FLOAT("float"),
    DITHERED_16("dithered_16"),
    SHAPED_16("shaped_16"),
    ;

    companion object {
        fun fromKey(key: String?): ProcessingOutput = entries.firstOrNull { it.key == key } ?: FLOAT
    }
}
