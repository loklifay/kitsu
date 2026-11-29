package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * The hidden-tracks screen's lists: only what a row shows, narrowed in SQL. [glob] is a case-folding
 * GLOB over title, artist and album (`LIKE` folds ASCII only), and null narrows nothing.
 */
@Dao
interface HiddenTrackDao {

    @Query(
        "SELECT id, title, artist, artwork_uri AS artworkUri FROM tracks WHERE is_hidden = 1 " +
            "AND (:glob IS NULL OR title GLOB :glob OR artist GLOB :glob OR album GLOB :glob) " +
            "ORDER BY title_key ASC",
    )
    fun observeHiddenEverywhere(glob: String?): Flow<List<HiddenTrackRow>>

    @Query(
        "SELECT id, title, artist, artwork_uri AS artworkUri FROM tracks WHERE library_hidden = 1 AND is_hidden = 0 " +
            "AND (:glob IS NULL OR title GLOB :glob OR artist GLOB :glob OR album GLOB :glob) " +
            "ORDER BY title_key ASC",
    )
    fun observeHiddenFromLibrary(glob: String?): Flow<List<HiddenTrackRow>>
}

data class HiddenTrackRow(val id: Long, val title: String, val artist: String, val artworkUri: String?)
