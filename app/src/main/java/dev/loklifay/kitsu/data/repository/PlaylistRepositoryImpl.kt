package dev.loklifay.kitsu.data.repository

import androidx.sqlite.db.SimpleSQLiteQuery
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.EntryPosition
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.data.local.entity.SmartRulesJson
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.search.substringGlob
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.RemovedEntry
import dev.loklifay.kitsu.domain.model.RuleField
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.allRules
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val transactions: TransactionRunner,
    private val trackDao: TrackDao,
) : PlaylistRepository {

    override fun search(query: String): Flow<List<Playlist>> =
        playlistDao.search(substringGlob(query)).mapListToDomain { it.toDomain() }

    override fun getUserPlaylists(): Flow<List<Playlist>> =
        playlistDao.getAllUserPlaylists().mapListToDomain { it.toDomain() }

    override fun getAllPlaylists(): Flow<List<Playlist>> =
        playlistDao.getAllNonSystemPlaylists().mapListToDomain { it.toDomain() }

    override fun getById(id: Long): Flow<Playlist?> = playlistDao.getById(id).map { it?.toDomain() }

    override fun getTracksForPlaylist(playlistId: Long): Flow<List<Track>> =
        playlistDao.getTracksForPlaylist(playlistId).mapListToDomain { it.toDomain() }

    override suspend fun getVisibleTrackIds(playlistId: Long): List<Long> = playlistDao.getVisibleTrackIds(playlistId)

    override fun observeTrackIdsInPlaylist(playlistId: Long): Flow<Set<Long>> =
        playlistDao.observeTrackIdsForPlaylist(playlistId).map { it.toSet() }

    override fun observePlaylistIdsContaining(trackId: Long): Flow<Set<Long>> =
        playlistDao.observePlaylistIdsContaining(trackId).map { it.toSet() }

    // A playlist holds all of them only if it holds all of every chunk, so the chunks intersect.
    override suspend fun playlistIdsContainingAll(trackIds: Collection<Long>): Set<Long> {
        val chunks = trackIds.distinct().chunked(SQL_BIND_CHUNK)
        if (chunks.isEmpty()) return emptySet()
        var holding: Set<Long>? = null
        for (chunk in chunks) {
            val found = playlistDao.getPlaylistIdsContainingAll(chunk, chunk.size).toSet()
            holding = holding?.intersect(found) ?: found
            if (holding.isEmpty()) break
        }
        return holding.orEmpty()
    }

    override suspend fun artworkOf(playlistId: Long, limit: Int): List<String> =
        playlistDao.getMosaicArtwork(playlistId, limit)

    override fun observePlaylistArtwork(): Flow<Map<Long, List<String>>> = playlistDao.observePlaylistArtwork()
        .map { rows ->
            rows.groupBy { it.playlistId }
                .mapValues { (_, entries) -> entries.map { it.artworkUri }.distinct().take(MOSAIC_TILES) }
        }
        .flowOn(Dispatchers.Default)

    override suspend fun createPlaylist(name: String, description: String?, coverUri: String?): Long =
        playlistDao.insert(PlaylistEntity(name = name, description = description, coverUri = coverUri))

    override suspend fun createWithEntries(
        name: String,
        trackIds: List<Long>,
        description: String?,
        icon: String,
    ): Long = transactions.inTransaction {
        val id = playlistDao.insert(PlaylistEntity(name = name, description = description, icon = icon))
        if (trackIds.isNotEmpty()) {
            insertAt(id, trackIds, firstPosition = 0)
            playlistDao.refreshCounts(id)
        }
        id
    }

    override suspend fun createFromTracks(name: String, trackIds: List<Long>): Int = transactions.inTransaction {
        val inLibrary = existingOf(trackIds)
        val taken = trackIds.filter { it in inLibrary }
        if (taken.isNotEmpty()) createWithEntries(name, taken)
        taken.size
    }

    override suspend fun updatePlaylistInfo(playlistId: Long, name: String, description: String?) =
        playlistDao.updatePlaylistInfo(playlistId, name, description)

    override suspend fun setIcon(playlistId: Long, icon: String) = playlistDao.updateIcon(playlistId, icon)

    override suspend fun setSortMode(playlistId: Long, sortMode: String) =
        playlistDao.updateSortMode(playlistId, sortMode)

    override suspend fun softDelete(playlistId: Long): Playlist? = transactions.inTransaction {
        val playlist = playlistDao.getByIdOnce(playlistId) ?: return@inTransaction null
        playlistDao.setDeleted(playlistId, true)
        playlist.toDomain()
    }

    // A smart playlist is not refreshed while deleted, so its stored result may be behind its rules.
    override suspend fun restore(playlistId: Long) {
        playlistDao.setDeleted(playlistId, false)
        if (playlistDao.getByIdOnce(playlistId)?.isSmart == true) refreshSmartPlaylist(playlistId)
    }

    override suspend fun purge(playlistId: Long): Boolean = playlistDao.purge(playlistId) > 0

    override suspend fun purgeDeleted(keep: Set<Long>): List<Long> =
        playlistDao.getDeletedIds().filter { it !in keep && purge(it) }

    override suspend fun duplicatePlaylist(playlistId: Long, newName: String): Long = transactions.inTransaction {
        val original = playlistDao.getByIdOnce(playlistId) ?: return@inTransaction -1L
        val newId = playlistDao.insert(
            PlaylistEntity(
                name = newName,
                description = original.description,
                coverUri = original.coverUri,
                isSmart = original.isSmart,
                smartRules = original.smartRules,
                icon = original.icon,
                sortMode = original.sortMode,
            ),
        )
        val entries = playlistDao.getAllEntries(playlistId)
        playlistDao.addTracksToPlaylist(
            entries.mapIndexed { index, entry -> entry.copy(id = 0, playlistId = newId, position = index) },
        )
        playlistDao.refreshCounts(newId)
        newId
    }

    override suspend fun setPinned(playlistId: Long, pinned: Boolean) = playlistDao.setPinned(playlistId, pinned)

    override suspend fun savePlaylistOrder(orderedIds: List<Long>) {
        transactions.inTransaction {
            orderedIds.forEachIndexed { index, id -> playlistDao.updateSortOrder(id, index) }
        }
    }

    override suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        addTracksToPlaylist(playlistId, listOf(trackId))
    }

    // One transaction from the position read to the count: two quick adds would take the same slot.
    // A smart playlist's rows are its rules' result, which the next refresh would overwrite.
    override suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>): List<Long> =
        transactions.inTransaction {
            val target = playlistDao.getByIdOnce(playlistId)
            if (target == null || target.isSmart) return@inTransaction emptyList()
            val maxPos = playlistDao.getMaxPosition(playlistId) ?: -1
            insertAt(playlistId, trackIds, firstPosition = maxPos + 1).also { playlistDao.refreshCounts(playlistId) }
        }

    override suspend fun removeEntries(playlistId: Long, entryIds: Collection<Long>): List<RemovedEntry> =
        transactions.inTransaction {
            val chunks = entryIds.toList().chunked(SQL_BIND_CHUNK)
            val removed = chunks.flatMap { playlistDao.getEntries(it) }.filter { it.playlistId == playlistId }
            chunks.forEach { playlistDao.deleteEntries(it) }
            playlistDao.refreshCounts(playlistId)
            removed.map(PlaylistTrackEntity::removed)
        }

    override suspend fun clearPlaylist(playlistId: Long): List<RemovedEntry> = transactions.inTransaction {
        val removed = playlistDao.getAllEntries(playlistId).map(PlaylistTrackEntity::removed)
        playlistDao.removeAllTracksFromPlaylist(playlistId)
        playlistDao.refreshCounts(playlistId)
        removed
    }

    override suspend fun restoreEntries(playlistId: Long, removed: List<RemovedEntry>) {
        if (removed.isEmpty()) return
        transactions.inTransaction {
            // Deleted for good while its undo toast was up: nothing left to put the entries into.
            if (playlistDao.getByIdOnce(playlistId) == null) return@inTransaction
            val inLibrary = existingOf(removed.map { it.trackId })
            val back = removed.filter { it.trackId in inLibrary }.sortedBy { it.position }
            if (back.isEmpty()) return@inTransaction
            // A stable sort over both, the restored ones first among equals: each goes back before
            // whatever took its position since, as an insert at that position would put it.
            val merged = (back.map(Slot::Restored) + playlistDao.getEntryPositions(playlistId).map(Slot::Kept))
                .sortedWith(compareBy<Slot> { it.position }.thenBy { it is Slot.Kept })
            val moved = ArrayList<EntryPosition>()
            val inserted = ArrayList<PlaylistTrackEntity>(back.size)
            merged.forEachIndexed { index, slot ->
                when (slot) {
                    is Slot.Kept -> if (slot.entry.position != index) moved += EntryPosition(slot.entry.id, index)

                    is Slot.Restored -> inserted += PlaylistTrackEntity(
                        playlistId = playlistId,
                        trackId = slot.entry.trackId,
                        position = index,
                        addedAt = slot.entry.addedAt,
                    )
                }
            }
            if (moved.isNotEmpty()) playlistDao.updatePositions(moved)
            playlistDao.addTracksToPlaylist(inserted)
            playlistDao.refreshCounts(playlistId)
        }
    }

    // Positions only: count and duration are unaffected.
    override suspend fun reorderEntries(playlistId: Long, entryIds: List<Long>) = transactions.inTransaction {
        val current = playlistDao.getEntryPositions(playlistId)
        val held = current.mapTo(HashSet()) { it.id }
        val named = entryIds.distinct().filter { it in held }
        val namedSet = named.toHashSet()
        val next = named.iterator()
        writeOrder(current, current.map { if (it.id in namedSet) next.next() else it.id })
    }

    override suspend fun moveEntry(playlistId: Long, entryId: Long, anchorEntryId: Long, after: Boolean) =
        transactions.inTransaction {
            val current = playlistDao.getEntryPositions(playlistId)
            val order = current.mapTo(ArrayList(current.size)) { it.id }
            if (entryId == anchorEntryId || !order.remove(entryId)) return@inTransaction
            val anchor = order.indexOf(anchorEntryId)
            if (anchor < 0) return@inTransaction
            order.add(if (after) anchor + 1 else anchor, entryId)
            writeOrder(current, order)
        }

    /**
     * Stores [order] as positions from 0, writing only the entries whose position changes: a move
     * rewrites the stretch it crossed, and equal positions are evened out.
     */
    private suspend fun writeOrder(current: List<EntryPosition>, order: List<Long>) {
        val stored = current.associate { it.id to it.position }
        val changed = order.mapIndexedNotNull { index, id -> EntryPosition(id, index).takeIf { stored[id] != index } }
        if (changed.isNotEmpty()) playlistDao.updatePositions(changed)
    }

    override suspend fun createSmartPlaylist(name: String, ruleGroup: SmartPlaylistRuleGroup): Long {
        val tracks = evaluateSmartPlaylistIds(ruleGroup)
        return transactions.inTransaction {
            val id = playlistDao.insert(
                PlaylistEntity(name = name, isSmart = true, smartRules = SmartRulesJson.encode(ruleGroup)),
            )
            storeSmartResult(id, tracks)
            id
        }
    }

    override suspend fun updateSmartPlaylistRules(playlistId: Long, ruleGroup: SmartPlaylistRuleGroup) {
        val tracks = evaluateSmartPlaylistIds(ruleGroup)
        transactions.inTransaction {
            playlistDao.updateSmartRules(playlistId = playlistId, rules = SmartRulesJson.encode(ruleGroup))
            storeSmartResult(playlistId, tracks)
        }
    }

    override suspend fun refreshSmartPlaylist(playlistId: Long): List<Long> {
        val playlist = playlistDao.getByIdOnce(playlistId) ?: return emptyList()
        return refreshStoredResult(playlist).orEmpty()
    }

    override suspend fun refreshAllSmartPlaylists() {
        playlistDao.getSmartPlaylistsList().forEach { refreshStoredResult(it) }
    }

    /**
     * Evaluates outside the transaction and stores only while the playlist still holds the rules evaluated.
     * Returns the stored result, or null for a playlist without rules or deleted meanwhile.
     */
    private suspend fun refreshStoredResult(playlist: PlaylistEntity): List<Long>? {
        val rules = playlist.smartRules ?: return null
        val tracks = evaluateSmartPlaylistIds(SmartRulesJson.decode(rules) ?: return null)
        return transactions.inTransaction {
            val current = playlistDao.getByIdOnce(playlist.id) ?: return@inTransaction null
            if (current.smartRules != rules) return@inTransaction playlistDao.getTrackIdsForPlaylist(playlist.id)
            storeSmartResult(playlist.id, tracks)
        }
    }

    /**
     * Stored so counts and row readers (Android Auto, the queue) see real content; an unchanged
     * result is skipped, since a rewrite re-emits every open playlist screen. Runs inside a transaction
     * and returns what it stored: tracks deleted since the rules were evaluated are dropped.
     */
    private suspend fun storeSmartResult(playlistId: Long, evaluated: List<Long>): List<Long> {
        val inLibrary = existingOf(evaluated)
        val trackIds = evaluated.filter { it in inLibrary }
        if (trackIds == playlistDao.getTrackIdsForPlaylist(playlistId)) return trackIds

        playlistDao.replaceTracks(
            playlistId,
            trackIds.mapIndexed { index, trackId ->
                PlaylistTrackEntity(playlistId = playlistId, trackId = trackId, position = index)
            },
        )
        // updated_at stays: a refresh runs on every launch and scan and must not re-sort the playlist list.
        playlistDao.refreshCountsQuietly(playlistId)
        return trackIds
    }

    // Ids that are not rows (a stream, an externally opened file, a deleted track) are dropped before the foreign key.
    private suspend fun insertAt(playlistId: Long, trackIds: List<Long>, firstPosition: Int): List<Long> {
        val inLibrary = existingOf(trackIds)
        val adding = trackIds.filter { it in inLibrary }
        if (adding.isEmpty()) return emptyList()
        return playlistDao.addTracksToPlaylist(
            adding.mapIndexed { index, trackId ->
                PlaylistTrackEntity(playlistId = playlistId, trackId = trackId, position = firstPosition + index)
            },
        )
    }

    /** The ids that are still rows; read inside the writing transaction, so the foreign key holds. */
    private suspend fun existingOf(trackIds: Collection<Long>): Set<Long> =
        trackIds.distinct().chunked(SQL_BIND_CHUNK).flatMapTo(HashSet()) { playlistDao.existingTrackIds(it) }

    override suspend fun evaluateSmartPlaylist(ruleGroup: SmartPlaylistRuleGroup): List<Track> {
        val query = smartQuery(ruleGroup, columns = "tracks.*")
        val rows = playlistDao.querySmartTracks(SimpleSQLiteQuery(query.sql, query.args.toTypedArray()))
        return withContext(Dispatchers.Default) { rows.map { it.toDomain() } }
    }

    override suspend fun evaluateSmartPlaylistIds(ruleGroup: SmartPlaylistRuleGroup): List<Long> {
        val query = smartQuery(ruleGroup, columns = "tracks.id")
        return playlistDao.querySmartIds(SimpleSQLiteQuery(query.sql, query.args.toTypedArray()))
    }

    private suspend fun smartQuery(ruleGroup: SmartPlaylistRuleGroup, columns: String): SmartPlaylistQuery {
        val composers = if (ruleGroup.tree.allRules().any { it.field == RuleField.COMPOSER }) {
            ComposerIndex(trackDao.getComposerRows())
        } else {
            null
        }
        return buildSmartQuery(ruleGroup, System.currentTimeMillis(), composers, columns)
    }

    override suspend fun convertSmartToRegular(playlistId: Long, name: String, trackIds: List<Long>?): Long {
        val source = playlistDao.getByIdOnce(playlistId) ?: return -1
        val ruleGroup = source.smartRules?.let(SmartRulesJson::decode) ?: return -1
        val content = trackIds ?: evaluateSmartPlaylistIds(ruleGroup)
        return transactions.inTransaction {
            val newId = playlistDao.insert(
                PlaylistEntity(
                    name = name,
                    description = source.description,
                    coverUri = source.coverUri,
                    icon = source.icon,
                    sortMode = source.sortMode,
                ),
            )
            insertAt(newId, content, firstPosition = 0)
            playlistDao.refreshCounts(newId)
            newId
        }
    }

    private companion object {
        const val MOSAIC_TILES = 4
    }
}

private fun PlaylistTrackEntity.removed() = RemovedEntry(trackId, position, addedAt)

/** One place in a playlist being refilled: an entry that stayed, or one coming back. */
private sealed interface Slot {
    val position: Int

    class Kept(val entry: EntryPosition) : Slot {
        override val position: Int get() = entry.position
    }

    class Restored(val entry: RemovedEntry) : Slot {
        override val position: Int get() = entry.position
    }
}
