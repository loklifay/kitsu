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

    /**
     * The ids whose files and rows are gone; [unchanged] files are rechecked under their hold, and any change aborts.
     */
    suspend fun delete(trackIds: Collection<Long>, unchanged: Map<String, FileVersion> = emptyMap()): Set<Long> {
        val deleted = trackIds.filterTo(LinkedHashSet()) { deleteOne(it, unchanged) }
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

    private suspend fun deleteOne(trackId: Long, unchanged: Map<String, FileVersion>): Boolean {
        repeat(MAX_ATTEMPTS) {
            val path = trackDao.getTrackById(trackId)?.takeIf { it.cue == null }?.filePath ?: return false
            val file = File(path)
            val deleted = fileMutations.of(file) {
                when (trackDao.getTrackById(trackId)?.filePath) {
                    null -> false

                    path -> if (!stillAsChecked(unchanged)) {
                        KitsuLog.i(TAG, "Kept ${file.name}: a file it was checked against changed since")
                        false
                    } else {
                        deleteFile(file).also { if (it) trackDao.deleteById(trackId) }
                    }

                    // Moved while this waited for the file: the next attempt goes after its new path.
                    else -> null
                }
            }
            if (deleted != null) return deleted
        }
        return false
    }

    private fun stillAsChecked(unchanged: Map<String, FileVersion>): Boolean =
        unchanged.all { (path, version) -> FileVersion.of(File(path)) == version }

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
