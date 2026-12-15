package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** What a rewrite always changes: a trim, a tag edit or a replaced file moves at least one of the two. */
data class FileVersion(val length: Long, val lastModified: Long) {
    companion object {
        fun of(file: File) = FileVersion(file.length(), file.lastModified())
    }
}

/** State of one copy of a duplicate group when the group was checked. */
data class CheckedCopy(val trackId: Long, val path: String, val version: FileVersion)

/**
 * Duplicate groups checked before a delete.
 * A copy may go only while every other copy is unchanged; copies removed by this delete leave their group.
 */
class CheckedCopies(groups: List<List<CheckedCopy>> = emptyList()) {

    private val groupOf: Map<Long, MutableList<CheckedCopy>> =
        groups.map { it.toMutableList() }.flatMap { group -> group.map { it.trackId to group } }.toMap()

    /** Files that must stay unchanged while [trackId] is deleted. */
    fun filesAround(trackId: Long): List<File> = groupOf[trackId].orEmpty().map { File(it.path) }

    /** False once another writer has rewritten, moved or removed a file in the groups of [trackIds]. */
    fun stillHold(trackIds: Collection<Long>): Boolean = trackIds.mapNotNull(groupOf::get).distinct().flatten()
        .all { FileVersion.of(File(it.path)) == it.version }

    /** Removes those of [trackIds] whose files are gone from their groups. */
    fun dropGone(trackIds: Collection<Long>) = trackIds.forEach { trackId ->
        groupOf[trackId]?.removeAll { it.trackId == trackId && !File(it.path).exists() }
    }
}

/**
 * Deletes tracks for the app and the Wi-Fi client; the path is reread under the file's hold,
 * so a racing move is followed.
 */
@Singleton
class TrackDeletion @Inject constructor(
    private val trackDao: TrackDao,
    private val fileMutations: FileMutations,
    private val graphWriter: LibraryGraphWriter,
    private val deletedTracks: DeletedTracks,
) {

    /** Returns the ids deleted. A track's group in [checked] is locked and compared before its file goes. */
    suspend fun delete(trackIds: Collection<Long>, checked: CheckedCopies = CheckedCopies()): Set<Long> {
        val deleted = trackIds.filterTo(LinkedHashSet()) { deleteOne(it, checked) }
        settle(deleted)
        return deleted
    }

    /**
     * For files the system deleted after the user's consent, by the approved paths. A row that has moved
     * since points at a file nobody approved, and stays.
     */
    suspend fun forgetDeleted(approved: Map<Long, String>): Set<Long> {
        val forgotten = approved.filterTo(LinkedHashMap()) { (trackId, path) ->
            val file = File(path)
            fileMutations.of(file) {
                val gone = trackDao.getTrackById(trackId)?.filePath == path && !file.exists()
                if (gone) trackDao.deleteById(trackId)
                gone
            }
        }.keys
        settle(forgotten)
        return forgotten
    }

    private suspend fun deleteOne(trackId: Long, checked: CheckedCopies): Boolean {
        repeat(MAX_ATTEMPTS) {
            val path = trackDao.getTrackById(trackId)?.takeIf { it.cue == null }?.filePath ?: return false
            val file = File(path)
            val deleted = fileMutations.ofAll(checked.filesAround(trackId) + file) {
                when (trackDao.getTrackById(trackId)?.filePath) {
                    null -> false

                    path -> if (!checked.stillHold(listOf(trackId))) {
                        KitsuLog.i(TAG, "Kept ${file.name}: a file it was checked against changed since")
                        false
                    } else {
                        deleteFile(file).also { gone ->
                            if (gone) {
                                trackDao.deleteById(trackId)
                                checked.dropGone(listOf(trackId))
                            }
                        }
                    }

                    // Moved while this waited for the file: the next attempt goes after its new path.
                    else -> null
                }
            }
            if (deleted != null) return deleted
        }
        return false
    }

    /** True once the file is gone, including one that was already missing. */
    private fun deleteFile(file: File): Boolean = try {
        file.delete() || !file.exists()
    } catch (e: SecurityException) {
        KitsuLog.w(TAG, "Cannot delete ${file.path}", e)
        false
    }

    private suspend fun settle(deleted: Set<Long>) {
        if (deleted.isEmpty()) return
        deletedTracks.announce(deleted)
        graphWriter.onTracksRemoved()
    }

    private companion object {
        const val TAG = "TrackDeletion"

        /** A file moved more often than this while a delete waited for it is left alone. */
        const val MAX_ATTEMPTS = 3
    }
}
