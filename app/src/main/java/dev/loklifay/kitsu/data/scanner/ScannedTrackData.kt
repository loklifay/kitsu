package dev.loklifay.kitsu.data.scanner

import dev.loklifay.kitsu.domain.model.TrackCue

data class ScannedTrackData(
    val title: String,
    val artist: String,
    val albumArtist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    /** What the index or the retriever says; the background read of extended tags has the last word. */
    val composer: String? = null,
    val duration: Long,
    val filePath: String,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String? = null,
    val bitrate: Int? = null,
    val sampleRate: Int? = null,
    val bitsPerSample: Int? = null,
    val artworkUri: String? = null,
    val folderPath: String,
    val dateModified: Long,
    /** Set by the MediaStore scan when [album] equals the folder's name; see [AlbumTagProbe]. */
    val albumMayBeFolderName: Boolean = false,
    /** Set on the tracks a cue sheet cut this file into; see `CueSplitter`. */
    val cue: TrackCue? = null,
    /** The file's cue sheet cannot be trusted, so its set of tracks is unknown. */
    val brokenSheet: Boolean = false,
    /** The source cannot report a genre, so a null [genre] means unknown, not absent. */
    val genreUnread: Boolean = false,
    /** Like [genreUnread], for [discNumber]. */
    val discUnread: Boolean = false,
)
