package dev.loklifay.kitsu.domain.model

/** Display order of the tracks inside a playlist; CUSTOM is the stored one. [key] goes into `playlists.sort_mode`. */
enum class PlaylistTrackSort(val key: String, val defaultDirection: SortDirection) {
    CUSTOM("", SortDirection.ASCENDING),
    TITLE("title", SortDirection.ASCENDING),
    ARTIST("artist", SortDirection.ASCENDING),
    ALBUM("album", SortDirection.ASCENDING),
    DURATION("duration", SortDirection.ASCENDING),
    ADDED("added", SortDirection.DESCENDING),
}

/** A playlist's chosen order, as stored per playlist: `title:asc`, `added:desc`, or blank for its own order. */
data class PlaylistTrackOrder(
    val sort: PlaylistTrackSort = PlaylistTrackSort.CUSTOM,
    val direction: SortDirection = sort.defaultDirection,
) {
    fun encode(): String = if (sort == PlaylistTrackSort.CUSTOM) {
        ""
    } else {
        sort.key + SEPARATOR + if (direction == SortDirection.ASCENDING) ASC else DESC
    }

    companion object {
        /** Unknown or damaged keys fall back to the playlist's own order. */
        fun decode(stored: String): PlaylistTrackOrder {
            val sort = PlaylistTrackSort.entries.firstOrNull {
                it != PlaylistTrackSort.CUSTOM && it.key == stored.substringBefore(SEPARATOR)
            } ?: return PlaylistTrackOrder()
            val direction = when (stored.substringAfter(SEPARATOR, missingDelimiterValue = "")) {
                ASC -> SortDirection.ASCENDING
                DESC -> SortDirection.DESCENDING
                else -> sort.defaultDirection
            }
            return PlaylistTrackOrder(sort, direction)
        }

        private const val SEPARATOR = ':'
        private const val ASC = "asc"
        private const val DESC = "desc"
    }
}
