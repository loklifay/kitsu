package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * A track and one of the artists its credit names (see `creditedArtists`); [position] 0 is the main
 * one. The credit stays on the track as tagged.
 */
@Entity(
    tableName = "track_artists",
    primaryKeys = ["track_id", "artist_id"],
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ArtistEntity::class,
            parentColumns = ["id"],
            childColumns = ["artist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("artist_id")],
)
data class TrackArtistEntity(
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "artist_id")
    val artistId: Long,
    val position: Int,
)
