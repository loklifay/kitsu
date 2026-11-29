package dev.loklifay.kitsu.domain.model

/**
 * Bauer's stereophonic-to-binaural presets (bs2b): below [cutoffHz] each ear hears the other channel
 * [feedDb] quieter than its own, the way it would from a pair of speakers.
 */
enum class CrossfeedPreset(val key: String, val cutoffHz: Int, val feedDb: Double) {
    OFF("off", cutoffHz = 0, feedDb = 0.0),
    DEFAULT("default", cutoffHz = 700, feedDb = 4.5),
    CHU_MOY("chu_moy", cutoffHz = 700, feedDb = 6.0),
    JAN_MEIER("jan_meier", cutoffHz = 650, feedDb = 9.5),
    ;

    companion object {
        /** A key this build does not know (a newer build's preset in a shared file) reads as off. */
        fun fromKey(key: String?): CrossfeedPreset = entries.firstOrNull { it.key == key } ?: OFF
    }
}
