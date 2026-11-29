package dev.loklifay.kitsu.domain.model

/** Which automatic transitions the crossfade overlaps; [key] is the stored preference value. */
enum class CrossfadeMode(val key: String) {
    ALWAYS("always"),
    SHUFFLE_ONLY("shuffle"),

    /** An album playing in order stays gapless. */
    EXCEPT_ALBUM("except_album"),

    /** [EXCEPT_ALBUM], and a fade does not spend itself on the silence at either edge. */
    SMART("smart"),
    ;

    companion object {
        fun fromKey(key: String): CrossfadeMode = entries.firstOrNull { it.key == key } ?: SMART
    }
}
