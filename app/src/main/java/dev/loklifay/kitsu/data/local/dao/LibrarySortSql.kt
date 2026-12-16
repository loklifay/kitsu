package dev.loklifay.kitsu.data.local.dao

import androidx.sqlite.db.SimpleSQLiteQuery
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.LISTED_FLAT
import dev.loklifay.kitsu.data.local.sqlText
import dev.loklifay.kitsu.data.search.substringGlob
import dev.loklifay.kitsu.domain.model.AlbumSortMode
import dev.loklifay.kitsu.domain.model.ArtistSortMode
import dev.loklifay.kitsu.domain.model.FolderSortMode
import dev.loklifay.kitsu.domain.model.PlaylistTrackOrder
import dev.loklifay.kitsu.domain.model.PlaylistTrackSort
import dev.loklifay.kitsu.domain.model.SortDirection
import dev.loklifay.kitsu.domain.model.TrackGrouping
import dev.loklifay.kitsu.domain.model.TrackSortMode

/**
 * The library tabs' statements, one per mode and direction; tie-breakers stay ascending and a missing year
 * sorts last either way.
 */
object LibrarySortSql {

    /**
     * The all-tracks tab as a [dev.loklifay.kitsu.domain.model.TrackOrder]. Each order ends on the id, so
     * equal keys keep one order between the snapshot and its pages, and the visibility index serves both directions.
     */
    fun trackOrder(mode: TrackSortMode, descending: Boolean, filter: String): SimpleSQLiteQuery {
        val d = direction(descending)
        val (railKey, order) = when (mode) {
            TrackSortMode.TITLE -> "t.title_key" to "t.title_key $d, t.id $d"
            TrackSortMode.ARTIST -> "t.artist_key" to "t.artist_key $d, t.title_key ASC, t.id ASC"
            TrackSortMode.ALBUM -> "t.album_key" to "t.album_key $d, t.disc_number, t.track_number, t.id ASC"
            TrackSortMode.DATE_ADDED -> null to "t.date_added $d, t.id $d"
            TrackSortMode.DURATION -> null to "t.duration $d, t.id $d"
            TrackSortMode.YEAR -> null to "t.year IS NULL, t.year $d, t.title_key ASC, t.id ASC"
            TrackSortMode.PLAY_COUNT -> null to "COALESCE(s.play_count, 0) $d, t.title_key ASC, t.id ASC"
        }
        val join = if (mode == TrackSortMode.PLAY_COUNT) "LEFT JOIN track_stats s ON s.track_id = t.id " else ""
        val narrowed = filterClause(filter)
        return SimpleSQLiteQuery(
            "SELECT t.id AS id, ${railKey?.let { "substr($it, 1, 1)" } ?: "NULL"} AS railKey FROM tracks t $join" +
                "WHERE ${visible(indexed = filter.isBlank())} ${narrowed.first} " +
                "ORDER BY ${if (filter.isBlank()) order else "+$order"}",
            narrowed.second,
        )
    }

    /**
     * The all-tracks tab cut into contiguous groups. Genres and composers are ordered by the raw tag only;
     * [dev.loklifay.kitsu.data.repository.TrackOrderRepository] orders those runs.
     */
    fun groupedTrackOrder(grouping: TrackGrouping, filter: String): SimpleSQLiteQuery {
        val order = when (grouping) {
            TrackGrouping.ARTIST -> "+t.artist_key, t.album_key, t.disc_number, t.track_number, t.title_key"

            TrackGrouping.ALBUM ->
                "t.album_id IS NULL, t.album_key, t.album_id, t.disc_number, t.track_number, t.title_key"

            TrackGrouping.YEAR -> "t.year IS NULL, t.year DESC, t.album_key, t.disc_number, t.track_number, t.title_key"

            TrackGrouping.GENRE -> "t.genre IS NULL, t.genre, t.artist_key, t.album_key, t.disc_number, t.track_number"

            TrackGrouping.COMPOSER ->
                "t.composer IS NULL, t.composer, t.album_key, t.disc_number, t.track_number, t.title_key"
        }
        val narrowed = filterClause(filter)
        return SimpleSQLiteQuery(
            "SELECT t.id AS id, t.artist AS artist, t.artist_key AS artistKey, t.album AS album, " +
                "t.album_id AS albumId, t.year AS year, t.genre AS genre, t.composer AS composer, " +
                "t.composer_sort AS composerSort FROM tracks t " +
                "WHERE ${visible(indexed = false)} ${narrowed.first} ORDER BY $order, t.id",
            narrowed.second,
        )
    }

    /**
     * A regular playlist's visible entries in [order], narrowed like the library's search row. Equal keys
     * keep the stored order in either direction, as a stable sort of the stored order would.
     */
    fun playlistEntries(playlistId: Long, order: PlaylistTrackOrder, filter: String): SimpleSQLiteQuery {
        val d = direction(order.direction == SortDirection.DESCENDING)
        val key = when (order.sort) {
            PlaylistTrackSort.CUSTOM -> null
            PlaylistTrackSort.TITLE -> "t.title_key"
            PlaylistTrackSort.ARTIST -> "t.artist_key"
            PlaylistTrackSort.ALBUM -> "COALESCE(t.album_key, '')"
            PlaylistTrackSort.DURATION -> "t.duration"
            PlaylistTrackSort.ADDED -> "pt.added_at"
        }
        val narrowed = filterClause(filter)
        return SimpleSQLiteQuery(
            "SELECT pt.id AS entryId, t.id AS id, t.duration AS duration FROM playlist_tracks pt " +
                "JOIN tracks t ON t.id = pt.track_id " +
                "JOIN playlists p ON p.id = pt.playlist_id AND p.is_deleted = 0 " +
                "WHERE pt.playlist_id = ? AND t.is_hidden = 0 ${narrowed.first} " +
                "ORDER BY ${key?.let { "$it $d, " }.orEmpty()}pt.position, pt.id",
            arrayOf<Any>(playlistId, *narrowed.second),
        )
    }

    /**
     * Visible tracks tagged with one of [tags], album by album.
     * The tags are inlined, as a composer can have thousands of them.
     */
    fun composerTracks(columns: String, tags: List<String>): SimpleSQLiteQuery = SimpleSQLiteQuery(
        "SELECT $columns FROM tracks WHERE composer IN (${tags.joinToString(", ", transform = ::sqlText)}) " +
            "AND is_hidden = 0 ORDER BY album_key, album_id, disc_number, track_number, title_key",
    )

    /**
     * The search row over the tab: a substring of the title, artist or album, folded as the search
     * screen folds it. SQLite's own LIKE folds ASCII only, so the pattern carries the classes itself.
     */
    private fun filterClause(filter: String): Pair<String, Array<Any>> {
        if (filter.isBlank()) return "" to emptyArray()
        val pattern = substringGlob(filter)
        return "AND (+t.title GLOB ? OR +t.artist GLOB ? OR +t.album GLOB ?)" to arrayOf(pattern, pattern, pattern)
    }

    fun albums(mode: AlbumSortMode, descending: Boolean): String {
        val d = direction(descending)
        val order = when (mode) {
            AlbumSortMode.NAME -> "name_key $d"
            AlbumSortMode.ARTIST -> "artist_key $d, name_key ASC"
            AlbumSortMode.YEAR -> "year IS NULL, year $d, name_key ASC"
            AlbumSortMode.TRACK_COUNT -> "track_count $d, name_key ASC"
            AlbumSortMode.DATE_ADDED -> "date_added $d"
        }
        return "SELECT * FROM albums WHERE track_count > 1 ORDER BY $order"
    }

    fun artists(mode: ArtistSortMode, descending: Boolean): String {
        val d = direction(descending)
        val order = when (mode) {
            ArtistSortMode.NAME -> "name_key $d"
            ArtistSortMode.TRACK_COUNT -> "track_count $d, name_key ASC"
            ArtistSortMode.ALBUM_COUNT -> "album_count $d, name_key ASC"
        }
        return "SELECT * FROM artists ORDER BY $order"
    }

    fun folders(mode: FolderSortMode, descending: Boolean): String {
        val d = direction(descending)
        val order = when (mode) {
            FolderSortMode.NAME -> "name_key $d"
            FolderSortMode.DATE -> "date_modified $d"
            FolderSortMode.TRACK_COUNT -> "track_count $d, name_key ASC"
        }
        return "SELECT * FROM folders WHERE $LISTED_FLAT ORDER BY $order"
    }

    /**
     * With no `ANALYZE` statistics SQLite takes the visibility index for any statement naming those columns,
     * which costs a row lookup per track (3x slower on 100 000). A unary `+` keeps a statement off the index.
     */
    private fun visible(indexed: Boolean): String =
        if (indexed) "t.is_hidden = 0 AND t.library_hidden = 0" else "+t.is_hidden = 0 AND +t.library_hidden = 0"

    private fun direction(descending: Boolean) = if (descending) "DESC" else "ASC"
}
