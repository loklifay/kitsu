package dev.loklifay.kitsu.domain.model

/** The genre, year and duration filters of the advanced search sheet; they narrow tracks only. */
data class AdvancedSearchFilters(
    val genres: Set<String> = emptySet(),
    val yearRange: IntRange? = null,
    val durationRangeMs: LongRange? = null,
) {
    val isActive: Boolean
        get() = genres.isNotEmpty() || yearRange != null || durationRangeMs != null

    val activeCount: Int
        get() = listOf(
            genres.isNotEmpty(),
            yearRange != null,
            durationRangeMs != null,
        ).count { it }
}

/** How the library's track list can be cut into groups with a header each. */
enum class TrackGrouping { ARTIST, ALBUM, YEAR, GENRE, COMPOSER }
