package dev.loklifay.kitsu.domain.model

/** Where the current queue was started from, so the app can navigate back to that list. */
data class PlaybackSource(
    val type: PlaybackSourceType = PlaybackSourceType.LIBRARY,
    val id: Long = 0L,
    /** Genre or composer name, or system-playlist type: the sources addressed by string rather than by id. */
    val key: String = "",
) {
    fun encode(): String = "${type.name}$SEPARATOR$id$SEPARATOR$key"

    /** False once the list it points at is gone (a deleted playlist, a folder dropped by a rescan). */
    val hasTarget: Boolean
        get() = when (type) {
            PlaybackSourceType.LIBRARY -> true

            PlaybackSourceType.GENRE, PlaybackSourceType.COMPOSER, PlaybackSourceType.SYSTEM_PLAYLIST,
            PlaybackSourceType.SEARCH, PlaybackSourceType.LIBRARY_FILTER,
            -> key.isNotBlank()

            else -> id > 0
        }

    companion object {
        // A space is safe: the type name and the id never contain one, and the trailing key takes the rest.
        private const val SEPARATOR = ' '
        private const val PART_COUNT = 3

        val Library = PlaybackSource()

        fun folder(id: Long) = PlaybackSource(PlaybackSourceType.FOLDER, id = id)

        fun album(id: Long) = PlaybackSource(PlaybackSourceType.ALBUM, id = id)

        fun artist(id: Long) = PlaybackSource(PlaybackSourceType.ARTIST, id = id)

        fun genre(name: String) = PlaybackSource(PlaybackSourceType.GENRE, key = name)

        fun composer(name: String) = PlaybackSource(PlaybackSourceType.COMPOSER, key = name)

        fun playlist(id: Long) = PlaybackSource(PlaybackSourceType.PLAYLIST, id = id)

        fun smartPlaylist(id: Long) = PlaybackSource(PlaybackSourceType.SMART_PLAYLIST, id = id)

        fun search(query: String) = PlaybackSource(PlaybackSourceType.SEARCH, key = query.trim())

        /** The library's track list narrowed by [query]; a blank one is the whole library. */
        fun libraryFiltered(query: String): PlaybackSource =
            if (query.isBlank()) Library else PlaybackSource(PlaybackSourceType.LIBRARY_FILTER, key = query.trim())

        fun systemPlaylist(type: String) = PlaybackSource(PlaybackSourceType.SYSTEM_PLAYLIST, key = type)

        fun decode(raw: String?): PlaybackSource {
            val parts = raw?.split(SEPARATOR, limit = PART_COUNT) ?: return Library
            if (parts.size != PART_COUNT) return Library
            val type = PlaybackSourceType.entries.firstOrNull { it.name == parts[0] } ?: return Library
            return PlaybackSource(type, parts[1].toLongOrNull() ?: 0L, parts[2])
        }
    }
}

fun Playlist.playbackSource(): PlaybackSource =
    if (isSmart) PlaybackSource.smartPlaylist(id) else PlaybackSource.playlist(id)

enum class PlaybackSourceType {
    LIBRARY,
    FOLDER,
    ALBUM,
    ARTIST,
    GENRE,
    COMPOSER,
    PLAYLIST,
    SMART_PLAYLIST,
    SYSTEM_PLAYLIST,
    SEARCH,
    LIBRARY_FILTER,
}
