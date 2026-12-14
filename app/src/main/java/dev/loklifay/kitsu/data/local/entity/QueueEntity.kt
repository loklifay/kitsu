package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One of the queues the user keeps side by side; a separate table from playlists, which carry covers and rules.
 */
@Entity(tableName = "queues")
data class QueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    /** A key the UI maps to a glyph (resource ids are unstable across builds); blank is the default. */
    @ColumnInfo(defaultValue = "") val icon: String = "",
    @ColumnInfo(name = "is_deleted", defaultValue = "0") val isDeleted: Boolean = false,
)

@Entity(
    tableName = "queue_tracks",
    foreignKeys = [
        ForeignKey(
            entity = QueueEntity::class,
            parentColumns = ["id"],
            childColumns = ["queue_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("queue_id"), Index("track_id")],
)
data class QueueTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "queue_id") val queueId: Long,
    @ColumnInfo(name = "track_id") val trackId: Long,
    val position: Int,
    /** Where the row stands in one of the queue's [QueueSourceEntity]s; null for a track added by hand. */
    @ColumnInfo(name = "source_position") val sourcePosition: Int? = null,
    @ColumnInfo(name = "source_generation") val sourceGeneration: Long? = null,
)

/**
 * A long list kept whole while the player holds a window of it (`QueueSourceFeeder`): one value, since
 * 100 000 rows would be a slow insert on every tap. Ids are not foreign keys, so a deleted track's id
 * keeps positions stable and is skipped on load.
 */
@Entity(
    tableName = "queue_sources",
    primaryKeys = ["queue_id", "generation"],
    foreignKeys = [
        ForeignKey(
            entity = QueueEntity::class,
            parentColumns = ["id"],
            childColumns = ["queue_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
class QueueSourceEntity(
    @ColumnInfo(name = "queue_id") val queueId: Long,
    /** Tells this list's items from those of the queue's other lists; the player's items carry it too. */
    val generation: Long,
    /** The track ids in list order, eight little-endian bytes each. */
    @ColumnInfo(name = "track_ids", typeAffinity = ColumnInfo.BLOB) val trackIds: ByteArray,
    /** Set while the queue is shuffled: the seed of the order the source is walked in. */
    @ColumnInfo(name = "shuffle_seed") val shuffleSeed: Long? = null,
    /** How many steps of the walk have not reached the player yet; the queue screen shows it. */
    @ColumnInfo(defaultValue = "0") val remaining: Int = 0,
    /** How many steps of the walk lie before the player's window; -1 for a walk that wraps round. */
    @ColumnInfo(defaultValue = "0") val earlier: Int = 0,
    /** Encoded [dev.loklifay.kitsu.domain.model.PlaybackSource]: the collection the list was taken from. */
    @ColumnInfo(name = "playback_source", defaultValue = "") val playbackSource: String = "",
)

/**
 * Where a queue stands. Its own table because it is written on every track change and pause, and Room
 * invalidates per table (the reason `track_stats` exists).
 */
@Entity(
    tableName = "queue_state",
    foreignKeys = [
        ForeignKey(
            entity = QueueEntity::class,
            parentColumns = ["id"],
            childColumns = ["queue_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class QueueStateEntity(
    @PrimaryKey @ColumnInfo(name = "queue_id") val queueId: Long,
    /** Stored as the row's `position`; `QueueDao.stateOf` and `updatePosition` translate it to and from an index. */
    @ColumnInfo(name = "current_index") val currentIndex: Int = 0,
    @ColumnInfo(name = "position_ms") val positionMs: Long = 0,
    /** Encoded [dev.loklifay.kitsu.domain.model.PlaybackSource]: which list this queue was started from. */
    @ColumnInfo(name = "playback_source") val playbackSource: String = "",
)
