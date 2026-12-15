package dev.loklifay.kitsu.data

import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.ArtistDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.dao.SortTagRow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackPlacement
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.ArtistEntity
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.TrackArtistEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.withSortKeys
import dev.loklifay.kitsu.data.scanner.AlbumTag
import dev.loklifay.kitsu.data.scanner.AlbumTagProbe
import dev.loklifay.kitsu.data.scanner.storageVolumeDepth
import dev.loklifay.kitsu.domain.model.creditedArtists
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * The one place that keeps the track → album → artist → folder graph consistent, for the scanner and
 * tag edits alike. A track counts for every artist its credit names (`track_artists`).
 */
@Singleton
class LibraryGraphWriter @Inject constructor(
    private val trackDao: TrackDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val folderDao: FolderDao,
    private val playlistDao: PlaylistDao,
    private val preferences: UserPreferencesRepository,
    private val transactions: TransactionRunner,
) {

    suspend fun getOrCreateFolder(folderPath: String, cache: MutableMap<String, Long>): Long? =
        cache[folderPath] ?: resolveFolder(folderPath)?.also { cache[folderPath] = it }

    private suspend fun resolveFolder(folderPath: String): Long? {
        folderDao.getByPath(folderPath)?.let { return it.id }

        val folder = File(folderPath)
        if (!folder.exists()) return null

        val id = folderDao.insert(
            FolderEntity(
                path = folderPath,
                name = folder.name,
                parentPath = folder.parent,
                dateModified = folder.lastModified(),
            ),
        )
        return if (id != -1L) id else folderDao.getByPath(folderPath)?.id
    }

    /**
     * Adds the missing parent folders up to the storage volume (the scan writes only folders holding
     * tracks), each with the latest `date_modified` below it. Returns how many rows it added.
     */
    suspend fun addFolderAncestors(): Int {
        val folders = folderDao.getAllOnce()
        val missing = missingFolderAncestors(folders.map { it.path })
        if (missing.isEmpty()) return 0
        val latestBelow = latestDatesBelow(missing, folders)
        transactions.inTransaction {
            for (path in missing) {
                folderDao.insert(
                    FolderEntity(
                        path = path,
                        name = path.substringAfterLast('/'),
                        parentPath = path.substringBeforeLast('/').ifEmpty { null },
                        dateModified = latestBelow[path] ?: 0L,
                    ),
                )
            }
        }
        return missing.size
    }

    suspend fun getOrCreateArtist(artistName: String, cache: MutableMap<String, Long>): Long? =
        cache[artistName] ?: resolveArtist(artistName)?.also { cache[artistName] = it }

    /** The artists [credit] names, main artist first; resolved ids go into [cache]. */
    suspend fun getOrCreateArtists(credit: String, cache: MutableMap<String, Long>): List<Long> =
        creditedArtists(credit).mapNotNull { getOrCreateArtist(it, cache) }

    /** Replaces the artist links of every track in [links] with the ids given, in credit order. */
    suspend fun linkArtists(links: Map<Long, List<Long>>) {
        if (links.isEmpty()) return
        links.keys.toList().chunked(SQL_BIND_CHUNK).forEach { artistDao.deleteLinks(it) }
        artistDao.insertLinks(
            links.flatMap { (trackId, artistIds) ->
                artistIds.mapIndexed { position, artistId -> TrackArtistEntity(trackId, artistId, position) }
            },
        )
    }

    private suspend fun resolveArtist(artistName: String): Long? {
        artistDao.getByName(artistName)?.let { return it.id }
        val id = artistDao.insert(ArtistEntity(name = artistName))
        return if (id != -1L) id else artistDao.getByName(artistName)?.id
    }

    suspend fun getOrCreateAlbum(
        album: AlbumIdentity,
        foldersAsAlbums: Boolean,
        cache: MutableMap<String, Long>,
    ): Long? {
        val key = albumCacheKey(album, foldersAsAlbums)
        return cache[key] ?: resolveAlbum(album, foldersAsAlbums)?.also { cache[key] = it }
    }

    private suspend fun resolveAlbum(album: AlbumIdentity, foldersAsAlbums: Boolean): Long? {
        val folderPath = if (foldersAsAlbums) album.folderPath else ""
        val existing = if (foldersAsAlbums) {
            albumDao.getByIdentity(album.name, album.artist, folderPath)
        } else {
            albumDao.getByNameAndArtist(album.name, album.artist)
        }
        if (existing != null) return existing.id

        val inserted = albumDao.insert(
            AlbumEntity(
                name = album.name,
                artist = album.artist,
                albumArtist = album.albumArtist,
                year = album.year,
                artworkUri = album.artworkUri,
                folderPath = folderPath,
            ),
        )
        // IGNORE returns -1 when a concurrent writer got there first (a Wi-Fi upload scanning one
        // file while a full scan runs); the row exists either way.
        return if (inserted != -1L) inserted else albumDao.getByIdentity(album.name, album.artist, folderPath)?.id
    }

    /**
     * Recomputes `track_count` for the rows given. The stats skip hidden tracks, so a group missing
     * from them gets zero rather than keeping its previous count.
     */
    suspend fun refreshCounts(albumIds: Collection<Long>, artistIds: Collection<Long>, folderIds: Collection<Long>) =
        transactions.inTransaction {
            if (albumIds.isNotEmpty()) {
                val albumStats = trackDao.getAlbumCountStats().associateBy { it.albumId }
                for (albumId in albumIds) {
                    val stat = albumStats[albumId]
                    albumDao.updateTrackCount(albumId, stat?.count ?: 0, stat?.totalDuration ?: 0L)
                }
                fillMissingAlbumYears(albumIds)
            }

            if (artistIds.isNotEmpty()) {
                val artistStats = trackDao.getArtistCountStats().associateBy { it.artistId }
                for (artistId in artistIds) {
                    val stat = artistStats[artistId]
                    artistDao.updateCounts(artistId, stat?.trackCount ?: 0, stat?.albumCount ?: 0)
                }
            }

            if (folderIds.isNotEmpty()) {
                val folderStats = trackDao.getFolderCountStats().associateBy { it.folderId }
                for (folderId in folderIds) {
                    folderDao.updateTrackCount(folderId, folderStats[folderId]?.count ?: 0)
                }
            }
        }

    /** [previous] holds the albums and artists the rewritten rows pointed at before. */
    suspend fun onTracksScanned(
        albumIds: Collection<Long>,
        artistIds: Collection<Long>,
        folderIds: Collection<Long>,
        previous: RetagOrigin,
    ): Unit = transactions.inTransaction {
        (previous.artistIds - artistIds.toSet()).chunked(SQL_BIND_CHUNK).forEach { artistDao.deleteOrphansAmong(it) }
        refreshCounts(previous.albumIds + albumIds, previous.artistIds + artistIds, folderIds)
        // A rewritten file may have another length.
        playlistDao.refreshOutdatedCounts()
    }

    suspend fun fillMissingAlbumYears(albumIds: Collection<Long>) =
        albumIds.distinct().chunked(SQL_BIND_CHUNK).forEach { albumDao.fillMissingYears(it) }

    suspend fun onTracksRemoved(): Unit = transactions.inTransaction {
        albumDao.deleteOrphans()
        artistDao.deleteOrphans()
        refreshCounts(
            albumIds = albumDao.getAllIds(),
            artistIds = artistDao.getAllIds(),
            folderIds = folderDao.getAllIds(),
        )
        playlistDao.refreshOutdatedCounts()
    }

    /** Every album, artist, folder and playlist counts only visible tracks, so a hide recounts what holds them. */
    suspend fun setHidden(trackIds: Collection<Long>, hidden: Boolean) = transactions.inTransaction {
        val tracks = placementsOf(trackIds)
        if (tracks.isEmpty()) return@inTransaction
        val ids = tracks.map { it.id }
        ids.chunked(SQL_BIND_CHUNK).forEach { trackDao.setHidden(it, hidden) }
        refreshCounts(
            albumIds = tracks.mapNotNullTo(mutableSetOf()) { it.albumId },
            artistIds = artistIdsOf(ids),
            folderIds = tracks.mapNotNullTo(mutableSetOf()) { it.folderId },
        )
        ids.chunked(SQL_BIND_CHUNK)
            .flatMapTo(mutableSetOf()) { playlistDao.getPlaylistIdsContaining(it) }
            .forEach { playlistDao.refreshCountsQuietly(it) }
    }

    suspend fun unhideAll() = setHidden(trackDao.getHiddenTrackIds(), hidden = false)

    suspend fun deleteTracks(trackIds: Collection<Long>) = transactions.inTransaction {
        trackIds.toList().chunked(SQL_BIND_CHUNK).forEach { trackDao.deleteByIds(it) }
        onTracksRemoved()
    }

    /**
     * Re-points the tracks at the artist and album their tags name and recounts both sides of the
     * move; [previous] is what they pointed at before the edit.
     */
    suspend fun onTracksRetagged(trackIds: Collection<Long>, previous: RetagOrigin) {
        // The same album rule the scan applies, or the next scan would move the track back.
        val foldersAsAlbums = preferences.scannerPreferences.first().foldersAsAlbums
        val artistCache = mutableMapOf<String, Long>()
        val links = mutableMapOf<Long, List<Long>>()
        val albumIds = mutableSetOf<Long>()
        val albumCache = mutableMapOf<String, Long>()

        for (track in trackDao.getTracksIn(trackIds)) {
            links[track.id] = getOrCreateArtists(track.artist, artistCache)

            val identity = albumIdentityOf(
                album = track.album,
                artist = track.artist,
                albumArtist = track.albumArtist,
                year = track.year,
                artworkUri = track.artworkUri,
                folderPath = File(track.filePath).parent.orEmpty(),
            )
            val albumId = identity?.let { getOrCreateAlbum(it, foldersAsAlbums, albumCache) }
            if (albumId != null) albumIds += albumId
            if (track.albumId != albumId) trackDao.updateAlbumId(track.id, albumId)
        }

        transactions.inTransaction {
            linkArtists(links)
            albumDao.deleteOrphans()
            artistDao.deleteOrphans()
            val artistIds = links.values.flatten().toSet() + previous.artistIds
            refreshCounts(albumIds + previous.albumIds, artistIds, emptyList())
        }
    }

    /** Tracks moved to another folder change albums only while folders count as albums. */
    suspend fun onTracksMoved(trackIds: Collection<Long>, previous: RetagOrigin) {
        if (!preferences.scannerPreferences.first().foldersAsAlbums) return
        onTracksRetagged(trackIds, previous)
        refreshSortNamesOf(trackDao.getTracksIn(trackIds))
    }

    /**
     * Gives albums and artists the most common sort name their tracks' tags carry. An artist takes
     * ARTISTSORT only from tracks credited to it alone (the tag sorts the whole credit).
     */
    suspend fun refreshSortNamesOf(tracks: Collection<TrackEntity>) =
        refreshSortNames(tracks.mapNotNull { it.albumId }, artistIdsOf(tracks.map { it.id }))

    private suspend fun refreshSortNames(albumIds: Collection<Long>, artistIds: Collection<Long>) {
        for (chunk in albumIds.distinct().chunked(SQL_BIND_CHUNK)) {
            val tags = trackDao.getSortTagsOfAlbums(chunk).groupBy { it.albumId }
            for (album in albumDao.getByIds(chunk)) {
                val rows = tags[album.id].orEmpty()
                val sorted = album.copy(
                    nameSort = rows.mapNotNull { it.albumSort }.mostCommon(),
                    artistSort = album.artist?.let { sortNameOf(it, rows) },
                ).withSortKeys()
                albumDao.updateSortNames(album.id, sorted.nameSort, sorted.nameKey, sorted.artistSort, sorted.artistKey)
            }
        }
        for (chunk in artistIds.distinct().chunked(SQL_BIND_CHUNK)) {
            val artists = artistDao.getByIds(chunk)
            val rows = artists.map { it.name }.chunked(SQL_BIND_CHUNK / 2)
                .flatMap { trackDao.getSortTagsOfArtists(it) }
            for (artist in artists) {
                val sorted = artist.copy(nameSort = sortNameOf(artist.name, rows)).withSortKeys()
                artistDao.updateSortName(artist.id, sorted.nameSort, sorted.nameKey)
            }
        }
    }

    /**
     * Takes the album off tracks whose "album" is only MediaStore's name for their folder and whose
     * file has no album tag. Returns how many tracks lost it.
     */
    suspend fun detachFolderNamedAlbums(probe: AlbumTagProbe): Int {
        val untagged = trackDao.getTracksWithFolderNamedAlbum()
            .filter { probe.read(it.filePath) == AlbumTag.Absent }
        if (untagged.isEmpty()) return 0

        val artistIds = artistIdsOf(untagged.map { it.id })
        transactions.inTransaction {
            untagged.map { it.id }.chunked(SQL_BIND_CHUNK).forEach { trackDao.clearAlbum(it) }
            albumDao.deleteOrphans()
            refreshCounts(
                albumIds = untagged.mapNotNullTo(mutableSetOf()) { it.albumId },
                artistIds = artistIds,
                folderIds = emptyList(),
            )
        }
        return untagged.size
    }

    /** Where [trackIds] sit in the graph now, to be handed back to [onTracksRetagged] after the edit. */
    suspend fun originOf(trackIds: Collection<Long>): RetagOrigin {
        val tracks = placementsOf(trackIds)
        return RetagOrigin(
            artistIds = artistIdsOf(trackIds).toSet(),
            albumIds = tracks.mapNotNullTo(mutableSetOf()) { it.albumId },
        )
    }

    private suspend fun artistIdsOf(trackIds: Collection<Long>): List<Long> =
        trackIds.chunked(SQL_BIND_CHUNK).flatMap { artistDao.getArtistIdsOfTracks(it) }.distinct()

    private suspend fun placementsOf(ids: Collection<Long>): List<TrackPlacement> =
        ids.chunked(SQL_BIND_CHUNK).flatMap { trackDao.getPlacements(it) }

    companion object {
        /** Must agree with the unique index on `albums`, or the cache and the database split albums differently. */
        fun albumCacheKey(album: AlbumIdentity, foldersAsAlbums: Boolean): String = if (foldersAsAlbums) {
            "${album.name}|${album.artist}|${album.folderPath}"
        } else {
            "${album.name}|${album.artist}"
        }
    }
}

/** The sort tag [rows] give the name [name], where it is the whole artist credit or the album artist. */
internal fun sortNameOf(name: String, rows: List<SortTagRow>): String? = rows.flatMap { row ->
    listOfNotNull(
        row.artistSort?.takeIf { row.artist == name },
        row.albumArtistSort?.takeIf { row.albumArtist == name },
    )
}.mostCommon()

private fun List<String>.mostCommon(): String? = groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

/**
 * The parent folders of [paths] that have no row of their own, down from the first folder below the
 * storage volume. Android paths always use '/', whatever the JVM running a test says.
 */
internal fun missingFolderAncestors(paths: Collection<String>): List<String> {
    val known = paths.toHashSet()
    val missing = LinkedHashSet<String>()
    for (path in paths) {
        val segments = path.split('/').filter { it.isNotEmpty() }
        for (depth in storageVolumeDepth(segments) + 1 until segments.size) {
            val ancestor = segments.take(depth).joinToString("/", prefix = "/")
            if (ancestor !in known) missing += ancestor
        }
    }
    return missing.toList()
}

private fun latestDatesBelow(paths: Collection<String>, folders: List<FolderEntity>): Map<String, Long> {
    val wanted = paths.toHashSet()
    val latest = HashMap<String, Long>()
    for (folder in folders) {
        var ancestor = folder.path.substringBeforeLast('/', missingDelimiterValue = "")
        while (ancestor.isNotEmpty()) {
            if (ancestor in wanted) latest[ancestor] = maxOf(latest[ancestor] ?: 0L, folder.dateModified)
            ancestor = ancestor.substringBeforeLast('/', missingDelimiterValue = "")
        }
    }
    return latest
}

fun albumIdentityOf(
    album: String?,
    artist: String,
    albumArtist: String?,
    year: Int?,
    artworkUri: String?,
    folderPath: String,
): AlbumIdentity? = album?.let {
    AlbumIdentity(
        name = it,
        artist = artist,
        albumArtist = albumArtist,
        year = year,
        artworkUri = artworkUri,
        folderPath = folderPath,
    )
}

/** The columns that identify and populate an `albums` row. */
data class AlbumIdentity(
    val name: String,
    val artist: String,
    val albumArtist: String? = null,
    val year: Int? = null,
    val artworkUri: String? = null,
    /** The track's folder; part of the unique index only while "folders as albums" is on. */
    val folderPath: String = "",
)

/** Where a set of retagged tracks pointed before the edit, so those rows get recounted too. */
data class RetagOrigin(val artistIds: Set<Long> = emptySet(), val albumIds: Set<Long> = emptySet()) {
    operator fun plus(other: RetagOrigin) = RetagOrigin(artistIds + other.artistIds, albumIds + other.albumIds)
}
