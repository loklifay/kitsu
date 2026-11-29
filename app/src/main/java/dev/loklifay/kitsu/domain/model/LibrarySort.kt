package dev.loklifay.kitsu.domain.model

enum class SortDirection { ASCENDING, DESCENDING }

/** The order a library tab lists in. [natural] is the direction a mode starts in when it is picked. */
enum class TrackSortMode(val natural: SortDirection) {
    TITLE(SortDirection.ASCENDING),
    ARTIST(SortDirection.ASCENDING),
    ALBUM(SortDirection.ASCENDING),
    DATE_ADDED(SortDirection.DESCENDING),
    DURATION(SortDirection.DESCENDING),
    PLAY_COUNT(SortDirection.DESCENDING),
    YEAR(SortDirection.DESCENDING),
}

enum class AlbumSortMode(val natural: SortDirection) {
    NAME(SortDirection.ASCENDING),
    ARTIST(SortDirection.ASCENDING),
    YEAR(SortDirection.DESCENDING),
    TRACK_COUNT(SortDirection.DESCENDING),
    DATE_ADDED(SortDirection.DESCENDING),
}

enum class ArtistSortMode(val natural: SortDirection) {
    NAME(SortDirection.ASCENDING),
    TRACK_COUNT(SortDirection.DESCENDING),
    ALBUM_COUNT(SortDirection.DESCENDING),
}

enum class FolderSortMode(val natural: SortDirection) {
    NAME(SortDirection.ASCENDING),
    DATE(SortDirection.DESCENDING),
    TRACK_COUNT(SortDirection.DESCENDING),
}

enum class GenreSortMode(val natural: SortDirection) {
    NAME(SortDirection.ASCENDING),
    TRACK_COUNT(SortDirection.DESCENDING),
}

enum class ComposerSortMode(val natural: SortDirection) {
    NAME(SortDirection.ASCENDING),
    TRACK_COUNT(SortDirection.DESCENDING),
}

/** A tab's order as it is stored: the mode's name, a colon, the direction's name. */
data class LibrarySort<M : Enum<M>>(val mode: M, val direction: SortDirection) {
    val descending: Boolean get() = direction == SortDirection.DESCENDING

    fun encode(): String = "${mode.name}:${direction.name}"

    companion object {
        /** Anything unreadable (never stored, or from a build with other modes) falls back to [default]. */
        inline fun <reified M : Enum<M>> decode(stored: String?, default: LibrarySort<M>): LibrarySort<M> {
            val (modeName, directionName) = stored?.split(':')?.takeIf { it.size == 2 } ?: return default
            val mode = enumValues<M>().firstOrNull { it.name == modeName } ?: return default
            val direction = SortDirection.entries.firstOrNull { it.name == directionName } ?: return default
            return LibrarySort(mode, direction)
        }
    }
}
