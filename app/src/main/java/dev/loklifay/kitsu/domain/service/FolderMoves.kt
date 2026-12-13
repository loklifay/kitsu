package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.database.sqlite.SQLiteException
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.movedUnder
import dev.loklifay.kitsu.util.writeAtomically
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * A folder rename spans three stores (disk, rows, DataStore) that cannot roll each other back, so it is
 * journalled first and finished before any scan, which would prune the moved rows with their plays.
 */
@Singleton
class FolderMoves @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val trackDao: TrackDao,
    private val folderDao: FolderDao,
    private val albumDao: AlbumDao,
    private val transactions: TransactionRunner,
    private val preferences: UserPreferencesRepository,
    private val relocatedFiles: RelocatedFiles,
) {
    internal val journal: File = File(context.filesDir, JOURNAL_NAME)

    /** Whether the scan rules, moved along with the folder, would refuse at [target] a track admitted at [source]. */
    suspend fun takesTracksOut(source: File, target: File): Boolean {
        val scanner = preferences.scannerPreferences.first()
        val scope = scanner.toScanRequest().scope
        val scopeAfter = scanner.copy(
            scanFolders = movedUnder(scanner.scanFolders, source.path, target.path),
            excludedFolders = movedUnder(scanner.excludedFolders, source.path, target.path),
        ).toScanRequest().scope
        val admitted = trackDao.getPathsUnder(source.path).filter(scope::admitsFile)
        return !movedUnder(admitted, source.path, target.path).all(scopeAfter::admitsFile)
    }

    /**
     * Moves [source] to [target] in all three stores; false when the disk refused it and nothing changed.
     * The journal holds one move, so [completePending] must settle the last one first.
     */
    suspend fun move(source: File, target: File): Boolean {
        if (journal.exists() || !record(source, target)) return false
        if (!source.renameTo(target)) {
            journal.delete()
            return false
        }
        return carryRenamed(source, target)
    }

    private suspend fun carryRenamed(source: File, target: File): Boolean = try {
        carry(source.path, target.path)
        journal.delete()
        true
    } catch (e: SQLiteException) {
        val restored = target.renameTo(source)
        KitsuLog.e(TAG, "Folder rename not stored (restored: $restored)", e, category = ErrorCategory.DATABASE)
        if (restored) journal.delete()
        false
    } catch (e: IOException) {
        // The rows already moved: the next scan finishes the settings before it reads them.
        KitsuLog.e(TAG, "Scanned folders not moved yet: ${e.message}", e, category = ErrorCategory.DATABASE)
        true
    }

    /**
     * Finishes a half-done move by what the disk says: only a target without its source was moved.
     * Throws while it cannot finish or the volume is not mounted, because a scan must not run over it.
     */
    suspend fun completePending() {
        val (from, to) = pending() ?: return
        val source = File(from)
        val target = File(to)
        when {
            source.exists() -> KitsuLog.w(TAG, "A folder rename never made on disk is dropped")

            target.exists() -> {
                KitsuLog.w(TAG, "Finishing a folder rename left half done", category = ErrorCategory.FILE_SYSTEM)
                carry(from, to)
            }

            source.parentFile?.exists() != true -> throw IOException("A folder rename waits for its volume: $from")

            else -> KitsuLog.w(TAG, "A folder renamed and then deleted outside the app is dropped: $from")
        }
        journal.delete()
    }

    private suspend fun carry(from: String, to: String) {
        transactions.inTransaction {
            folderDao.movePathPrefix(from, to)
            folderDao.getByPath(to)?.let { folder ->
                val name = File(to).name
                folderDao.rename(folder.id, name, name.toSortKey())
            }
            trackDao.movePathPrefix(from, to)
            albumDao.movePathPrefix(from, to)
        }
        relocatedFiles.announce(Relocation.Folder(from, to))
        preferences.moveLibraryScopePaths(from, to)
    }

    private fun record(source: File, target: File): Boolean = try {
        writeAtomically(journal) { out ->
            out.write("${source.path}\n${target.path}".toByteArray())
            true
        }
    } catch (e: IOException) {
        KitsuLog.e(TAG, "Folder rename not started: the move could not be written down", e, ErrorCategory.FILE_SYSTEM)
        false
    }

    private fun pending(): Pair<String, String>? {
        if (!journal.exists()) return null
        val lines = try {
            journal.readLines()
        } catch (e: IOException) {
            throw IOException("A folder rename is pending and its record cannot be read", e)
        }
        val from = lines.getOrNull(0)?.takeIf { it.isNotBlank() }
        val to = lines.getOrNull(1)?.takeIf { it.isNotBlank() }
        if (from == null || to == null) {
            // Cut short while it was written: the rename it announces never started.
            journal.delete()
            return null
        }
        return from to to
    }

    private companion object {
        const val TAG = "FolderMoves"
        const val JOURNAL_NAME = "folder_move.txt"
    }
}
