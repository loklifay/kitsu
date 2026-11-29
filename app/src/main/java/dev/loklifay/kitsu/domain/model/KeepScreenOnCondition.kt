package dev.loklifay.kitsu.domain.model

/**
 * When the app keeps the screen awake; any one that holds is enough. [key] is stored, so never rename it.
 * Stored as the keys joined by commas, or "off" for none.
 */
enum class KeepScreenOnCondition(val key: String) {
    PLAYER_OPEN("player"),
    PLAYING("playing"),
    LYRICS_OPEN("lyrics"),
    ;

    companion object {
        private const val SEPARATOR = ","
        private const val NONE = "off"

        /** Unknown keys (from a newer build or a hand-edited backup) are skipped; the rest still decode. */
        fun decode(stored: String?): Set<KeepScreenOnCondition> =
            stored.orEmpty().split(SEPARATOR).mapNotNullTo(mutableSetOf()) { key ->
                entries.firstOrNull { it.key == key.trim() }
            }

        /** In declaration order, so a value does not change with the order the switches were flipped. */
        fun encode(conditions: Set<KeepScreenOnCondition>): String =
            entries.filter { it in conditions }.joinToString(SEPARATOR) { it.key }.ifEmpty { NONE }
    }
}
