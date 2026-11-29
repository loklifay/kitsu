package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import dev.loklifay.kitsu.domain.model.MusicBrainzIds

/**
 * A track's MusicBrainz identifiers, kept out of `tracks` to keep list rows small. A track whose file names none
 * has no row. Lists are `;`-joined.
 */
@Entity(
    tableName = "track_musicbrainz",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class TrackMusicBrainzEntity(
    @PrimaryKey
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "recording_id")
    val recordingId: String?,
    @ColumnInfo(name = "release_track_id")
    val releaseTrackId: String?,
    @ColumnInfo(name = "release_id")
    val releaseId: String?,
    @ColumnInfo(name = "release_group_id")
    val releaseGroupId: String?,
    @ColumnInfo(name = "artist_ids")
    val artistIds: String?,
    @ColumnInfo(name = "album_artist_ids")
    val albumArtistIds: String?,
    @ColumnInfo(name = "work_ids")
    val workIds: String?,
) {
    fun toDomain() = MusicBrainzIds(
        recordingId = recordingId,
        releaseTrackId = releaseTrackId,
        releaseId = releaseId,
        releaseGroupId = releaseGroupId,
        artistIds = artistIds.splitIds(),
        albumArtistIds = albumArtistIds.splitIds(),
        workIds = workIds.splitIds(),
    )

    companion object {
        fun of(trackId: Long, ids: MusicBrainzIds) = TrackMusicBrainzEntity(
            trackId = trackId,
            recordingId = ids.recordingId,
            releaseTrackId = ids.releaseTrackId,
            releaseId = ids.releaseId,
            releaseGroupId = ids.releaseGroupId,
            artistIds = ids.artistIds.joinIds(),
            albumArtistIds = ids.albumArtistIds.joinIds(),
            workIds = ids.workIds.joinIds(),
        )
    }
}

private const val ID_SEPARATOR = ";"

private fun List<String>.joinIds(): String? = ifEmpty { null }?.joinToString(ID_SEPARATOR)

private fun String?.splitIds(): List<String> = this?.split(ID_SEPARATOR)?.filter { it.isNotEmpty() }.orEmpty()
