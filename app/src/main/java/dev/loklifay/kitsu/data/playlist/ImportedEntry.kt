package dev.loklifay.kitsu.data.playlist

enum class PlaylistFileFormat { M3U, PLS, CSV }

/**
 * One line of an imported playlist, before matching. A Spotify export has no [filePath], so metadata is the only key.
 */
data class ImportedEntry(
    val filePath: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long? = null,
    /** Which track of the cue image at [filePath] the entry was; only Kitsu's own backups carry it. */
    val cueTrack: Int? = null,
) {
    val isEmpty: Boolean
        get() = filePath.isNullOrBlank() && title.isNullOrBlank() && artist.isNullOrBlank()

    val label: String
        get() = when {
            !artist.isNullOrBlank() && !title.isNullOrBlank() -> "$artist — $title"
            !title.isNullOrBlank() -> title
            !filePath.isNullOrBlank() -> filePath.substringAfterLast('/').substringAfterLast('\\')
            else -> artist.orEmpty()
        }
}

data class ParsedPlaylist(val name: String, val format: PlaylistFileFormat, val entries: List<ImportedEntry>)

/**
 * MIME filter of the picker: most document providers report `.m3u` as `application/octet-stream`; a trailing
 * wildcard voids every type before it.
 */
val PLAYLIST_MIME_TYPES = arrayOf(
    "audio/x-mpegurl",
    "audio/mpegurl",
    "application/vnd.apple.mpegurl",
    "audio/x-scpls",
    "text/csv",
    "text/comma-separated-values",
    "text/tab-separated-values",
    "text/plain",
    "application/octet-stream",
)
