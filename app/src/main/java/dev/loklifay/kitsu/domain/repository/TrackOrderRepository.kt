package dev.loklifay.kitsu.domain.repository

import dev.loklifay.kitsu.domain.model.LibrarySort
import dev.loklifay.kitsu.domain.model.PlaylistTrackOrder
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackGrouping
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.TrackSortMode
import kotlinx.coroutines.flow.Flow

/**
 * Track lists too long to hold as rows: each is observed as a [TrackOrder], re-read on every write to
 * the tracks, and a screen loads [rows] for the page it shows.
 */
interface TrackOrderRepository {
    /** The all-tracks tab, narrowed by the [filter] its search row holds. */
    fun observeLibrary(sort: LibrarySort<TrackSortMode>, filter: String): Flow<TrackOrder>

    /** The all-tracks tab in [grouping]'s runs and order. */
    fun observeLibraryGrouped(grouping: TrackGrouping, filter: String): Flow<TrackOrder>

    // A non-blank filter narrows each of these as the library's search row does.

    fun observeGenre(genre: String, filter: String = ""): Flow<TrackOrder>

    /** The folder's own tracks, not its branch's. */
    fun observeFolder(folderId: Long, filter: String = ""): Flow<TrackOrder>

    fun observeAlbum(albumId: Long, filter: String = ""): Flow<TrackOrder>

    /** Every track that credits the artist, as the main one or a featured one. */
    fun observeArtist(artistId: Long, filter: String = ""): Flow<TrackOrder>

    /** Every track naming the composer in any spelling, album by album, as the composer's screen lists them. */
    fun observeComposer(composer: String): Flow<TrackOrder>

    fun observeFavorites(filter: String = ""): Flow<TrackOrder>

    fun observeRecentlyAdded(since: Long, filter: String = ""): Flow<TrackOrder>

    /** A regular playlist's visible entries in [order], each row carrying its entry id. */
    fun observePlaylistEntries(playlistId: Long, order: PlaylistTrackOrder, filter: String = ""): Flow<TrackOrder>

    /** A playlist's stored rows; a smart playlist's are its last evaluated result. */
    fun observePlaylist(playlistId: Long): Flow<TrackOrder>

    /** The rows of [ids] in no particular order; an id no longer in the library is simply missing. */
    suspend fun rows(ids: List<Long>): List<Track>
}
