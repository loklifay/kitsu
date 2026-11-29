package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.TrackCue

@Entity(
    tableName = "tracks",
    foreignKeys = [
        ForeignKey(
            entity = AlbumEntity::class,
            parentColumns = ["id"],
            childColumns = ["album_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folder_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        // A cue image is several rows, one per track of its sheet; a plain file has cue_track 0.
        Index(value = ["file_path", "cue_track"], unique = true),
        Index("title"),
        Index("artist"),
        Index("album"),
        Index("album_id"),
        Index("genre"),
        Index("folder_id"),
        Index("is_favorite"),
        Index("date_added"),
        Index("title_key"),
        Index("artist_key"),
        Index("album_key"),
        // The all-tracks tab's orders (`LibrarySortSql.trackOrder`), read off the index alone: without
        // the visibility columns in front, every row is a lookup into the table.
        Index(value = ["is_hidden", "library_hidden", "title_key"]),
        Index(value = ["is_hidden", "library_hidden", "artist_key", "title_key"]),
        Index(value = ["is_hidden", "library_hidden", "album_key", "disc_number", "track_number"]),
        Index(value = ["is_hidden", "library_hidden", "date_added"]),
        Index(value = ["is_hidden", "library_hidden", "duration"]),
    ],
)
data class TrackEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val artist: String,
    @ColumnInfo(name = "album_artist")
    val albumArtist: String? = null,
    val album: String? = null,
    @ColumnInfo(name = "album_id")
    val albumId: Long? = null,
    val genre: String? = null,
    val year: Int? = null,
    @ColumnInfo(name = "track_number")
    val trackNumber: Int? = null,
    @ColumnInfo(name = "disc_number")
    val discNumber: Int? = null,
    val duration: Long,
    @ColumnInfo(name = "file_path")
    val filePath: String,
    @ColumnInfo(name = "file_name")
    val fileName: String,
    @ColumnInfo(name = "file_size")
    val fileSize: Long,
    @ColumnInfo(name = "mime_type")
    val mimeType: String? = null,
    val bitrate: Int? = null,
    @ColumnInfo(name = "sample_rate")
    val sampleRate: Int? = null,
    @ColumnInfo(name = "bits_per_sample")
    val bitsPerSample: Int? = null,
    @ColumnInfo(name = "artwork_uri")
    val artworkUri: String? = null,
    @ColumnInfo(name = "folder_id")
    val folderId: Long? = null,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = false,
    @ColumnInfo(name = "date_added")
    val dateAdded: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "date_modified")
    val dateModified: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "is_hidden", defaultValue = "0")
    val isHidden: Boolean = false,
    /** Out of the all-tracks list and the library-wide shuffles only; albums, folders and search keep it. */
    @ColumnInfo(name = "library_hidden", defaultValue = "0")
    val hiddenFromLibrary: Boolean = false,
    @ColumnInfo(name = "title_key", defaultValue = "")
    val titleKey: String = "",
    @ColumnInfo(name = "artist_key", defaultValue = "")
    val artistKey: String = "",
    @ColumnInfo(name = "album_key")
    val albumKey: String? = null,
    @ColumnInfo(name = "file_name_key", defaultValue = "")
    val fileNameKey: String = "",
    @ColumnInfo(name = "cue_track", defaultValue = "0")
    val cueTrack: Int = 0,
    @ColumnInfo(name = "cue_start_us", defaultValue = "0")
    val cueStartUs: Long = 0,
    /** Null for the end of the file. */
    @ColumnInfo(name = "cue_end_us")
    val cueEndUs: Long? = null,
    @ColumnInfo(name = "cue_sheet")
    val cueSheet: String? = null,
    val composer: String? = null,
    val lyricist: String? = null,
    val conductor: String? = null,
    val orchestra: String? = null,
    val work: String? = null,
    val movement: String? = null,
    @ColumnInfo(name = "movement_number")
    val movementNumber: Int? = null,
    @ColumnInfo(name = "movement_count")
    val movementCount: Int? = null,
    val bpm: Int? = null,
    @ColumnInfo(name = "title_sort")
    val titleSort: String? = null,
    @ColumnInfo(name = "artist_sort")
    val artistSort: String? = null,
    @ColumnInfo(name = "album_sort")
    val albumSort: String? = null,
    @ColumnInfo(name = "album_artist_sort")
    val albumArtistSort: String? = null,
    @ColumnInfo(name = "composer_sort")
    val composerSort: String? = null,
    /**
     * The `date_modified` the extended tags were read at; null until the background read reaches the
     * row. Any other value than [dateModified] means the file changed since and is read again.
     */
    @ColumnInfo(name = "extended_tags_modified")
    val extendedTagsModified: Long? = null,
) {
    val cue: TrackCue?
        get() = cueSheet?.takeIf { cueTrack > 0 }?.let { TrackCue(cueTrack, cueStartUs, cueEndUs, it) }

    val extendedTags: ExtendedTags
        get() = ExtendedTags(
            composer = composer,
            lyricist = lyricist,
            conductor = conductor,
            orchestra = orchestra,
            work = work,
            movement = movement,
            movementNumber = movementNumber,
            movementCount = movementCount,
            bpm = bpm,
            titleSort = titleSort,
            artistSort = artistSort,
            albumSort = albumSort,
            albumArtistSort = albumArtistSort,
            composerSort = composerSort,
        )

    /**
     * [tags] as read from the file whose modification time was [readAt]. The file's [fileYear] beats MediaStore's,
     * which misses a Vorbis `DATE` and would keep an edited one stale; a cue track keeps its sheet's year.
     */
    fun withExtendedTags(tags: ExtendedTags, readAt: Long, fileYear: Int? = null): TrackEntity = copy(
        year = if (cueTrack > 0) year ?: fileYear else fileYear ?: year,
        composer = tags.composer,
        lyricist = tags.lyricist,
        conductor = tags.conductor,
        orchestra = tags.orchestra,
        work = tags.work,
        movement = tags.movement,
        movementNumber = tags.movementNumber,
        movementCount = tags.movementCount,
        bpm = tags.bpm,
        titleSort = tags.titleSort,
        artistSort = tags.artistSort,
        albumSort = tags.albumSort,
        albumArtistSort = tags.albumArtistSort,
        composerSort = tags.composerSort,
        extendedTagsModified = readAt,
    )
}
