package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.dao.PlaylistEntryRef
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Playlists for the Wi-Fi client. Entry ids come from the browser, and the repository writes them
 * without asking which playlist they belong to, so every write is checked against the playlist first.
 */
@Singleton
class WifiPlaylists @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val playlistRepository: PlaylistRepository,
) {

    /** Smart playlists keep their evaluated rows too, so one read serves both kinds. */
    suspend fun all(): List<Pair<PlaylistEntity, List<PlaylistEntryRef>>> = withContext(Dispatchers.IO) {
        playlistDao.getAllNonSystemPlaylists().first().map { it to playlistDao.getEntryRefs(it.id) }
    }

    suspend fun add(playlistId: Long, trackIds: List<Long>): Boolean = withContext(Dispatchers.IO) {
        val playlist = editable(playlistId) ?: return@withContext false
        if (trackIds.isNotEmpty()) playlistRepository.addTracksToPlaylist(playlist.id, trackIds)
        trackIds.isNotEmpty()
    }

    suspend fun create(name: String, trackIds: List<Long>): Long = withContext(Dispatchers.IO) {
        playlistRepository.createWithEntries(name, trackIds)
    }

    suspend fun remove(playlistId: Long, entryIds: List<Long>): Boolean = withContext(Dispatchers.IO) {
        val playlist = editable(playlistId) ?: return@withContext false
        val own = ownEntries(entryIds, playlistDao.getEntryRefs(playlist.id)) ?: return@withContext false
        playlistRepository.removeEntries(playlist.id, own)
        true
    }

    suspend fun reorder(playlistId: Long, entryIds: List<Long>): Boolean = withContext(Dispatchers.IO) {
        val playlist = editable(playlistId) ?: return@withContext false
        if (!isFullOrder(entryIds, playlistDao.getEntryRefs(playlist.id))) return@withContext false
        playlistRepository.reorderEntries(playlist.id, entryIds)
        true
    }

    /** Smart playlists are filled by their rules and never change by hand. */
    private suspend fun editable(playlistId: Long): PlaylistEntity? =
        playlistDao.getByIdOnce(playlistId)?.takeUnless { it.isSmart }

    internal companion object {
        /** The requested entries when every one belongs to this playlist, else null. */
        fun ownEntries(requested: List<Long>, entries: List<PlaylistEntryRef>): List<Long>? {
            val own = entries.mapTo(HashSet()) { it.entryId }
            return requested.distinct().takeIf { it.isNotEmpty() && own.containsAll(it) }
        }

        /** A new order must name every entry exactly once: positions are rewritten from it as a whole. */
        fun isFullOrder(requested: List<Long>, entries: List<PlaylistEntryRef>): Boolean =
            requested.size == entries.size && requested.toSet() == entries.mapTo(HashSet()) { it.entryId }
    }
}
