package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Kitsu's own EBU R128 measurement of a file without ReplayGain tags, valid while [dateModified] matches the
 * track's; a null [integratedLufs] means nothing to measure. The block histogram lets an album be gated unseen.
 */
@Entity(
    tableName = "track_loudness",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
class TrackLoudnessEntity(
    @PrimaryKey
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "date_modified")
    val dateModified: Long,
    @ColumnInfo(name = "integrated_lufs")
    val integratedLufs: Double?,
    @ColumnInfo(name = "peak")
    val peak: Float?,
    @ColumnInfo(name = "histogram", typeAffinity = ColumnInfo.BLOB)
    val histogram: ByteArray?,
)
