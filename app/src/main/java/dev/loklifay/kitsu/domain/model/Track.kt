package dev.loklifay.kitsu.domain.model

data class Track(
    val id: Long = 0,
    val title: String,
    val artist: String,
    val albumArtist: String? = null,
    val album: String? = null,
    val albumId: Long? = null,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val duration: Long,
    val filePath: String,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String? = null,
    val bitrate: Int? = null,
    val sampleRate: Int? = null,
    val bitsPerSample: Int? = null,
    val artworkUri: String? = null,
    val folderId: Long? = null,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val hiddenFromLibrary: Boolean = false,
    val dateAdded: Long = 0,
    /** Null when the query that produced this track did not read `track_stats`, not "never played". */
    val stats: TrackStats? = null,
    /** Set for a track a cue sheet cuts out of [filePath]; null for a track that is the whole file. */
    val cue: TrackCue? = null,
    val extended: ExtendedTags = ExtendedTags(),
)

/**
 * Where a track sits inside a cue image, in the image's own time; [endUs] null is the end of the file.
 * Microseconds, because playback cuts the image on the sample.
 */
data class TrackCue(val number: Int, val startUs: Long, val endUs: Long?, val sheetPath: String) {
    init {
        require(number > 0) { "Cue track numbers start at 1" }
    }
}

/** What playback has recorded about a track. Lives in its own table; see `TrackStatsEntity`. */
data class TrackStats(val playCount: Int = 0, val lastPlayedAt: Long? = null, val savedPosition: Long = 0)

/**
 * Whether the track is its whole file. A cue track shares its file with the rest of its image, so
 * nothing that rewrites, cuts, hands out or deletes the file may act on it alone.
 */
val Track.ownsFile: Boolean get() = cue == null

/** Whether the track is a row of `tracks`: a stream plays as id 0 and an externally opened file as a negative id. */
val Track.isLibraryTrack: Boolean get() = id > 0

/** True for a library track that owns its whole file; a cue track does not. */
val Track.isShareable: Boolean get() = isLibraryTrack && ownsFile

/** The counters as they stand, all-zero when this track came from a query that did not read them. */
val Track.knownStats: TrackStats get() = stats ?: TrackStats()
