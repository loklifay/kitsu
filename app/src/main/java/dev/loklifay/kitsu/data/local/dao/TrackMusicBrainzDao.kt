package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.TrackMusicBrainzEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackMusicBrainzDao {

    @Query("SELECT * FROM track_musicbrainz WHERE track_id = :trackId")
    suspend fun get(trackId: Long): TrackMusicBrainzEntity?

    @Query("SELECT * FROM track_musicbrainz WHERE track_id = :trackId")
    fun observe(trackId: Long): Flow<TrackMusicBrainzEntity?>

    /**
     * The release an album's tracks name most often, with its group.
     */
    @Query(
        """
        SELECT m.* FROM track_musicbrainz m JOIN tracks t ON t.id = m.track_id
        WHERE t.album_id = :albumId AND m.release_id IS NOT NULL
        GROUP BY m.release_id ORDER BY COUNT(*) DESC LIMIT 1
    """,
    )
    suspend fun releaseOfAlbum(albumId: Long): TrackMusicBrainzEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<TrackMusicBrainzEntity>)

    @Query("DELETE FROM track_musicbrainz WHERE track_id IN (:trackIds)")
    suspend fun delete(trackIds: List<Long>)
}
