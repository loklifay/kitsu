package dev.loklifay.kitsu.domain.service

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.writeAtomically
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Properties
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Write-ahead record of the tracks put into a system delete dialog. The system deletes them on consent even
 * when this process is gone by then, so [reconcile] forgets the rows such a process left behind.
 */
@Singleton
class DeleteJournal internal constructor(private val directory: File, private val trackDeletion: TrackDeletion) {

    @Inject
    constructor(@ApplicationContext context: Context, trackDeletion: TrackDeletion) :
        this(File(context.filesDir, JOURNAL_DIR), trackDeletion)

    /** Entries this process still waits on; [reconcile] leaves them to their delete. */
    private val live: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Records [batch], track id to path, before its dialog; null when it could not be stored. */
    fun record(batch: Map<Long, String>): String? {
        val id = UUID.randomUUID().toString()
        val properties = Properties()
        batch.forEach { (trackId, path) -> properties.setProperty(trackId.toString(), path) }
        live += id
        val stored = try {
            directory.mkdirs()
            writeAtomically(entryOf(id)) { out ->
                properties.store(out, null)
                (out as FileOutputStream).fd.sync()
                true
            }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Could not record a delete of ${batch.size} files", e, category = ErrorCategory.FILE_SYSTEM)
            false
        }
        if (!stored) live -= id
        return id.takeIf { stored }
    }

    fun clear(entries: Collection<String>) {
        for (id in entries) {
            entryOf(id).delete()
            live -= id
        }
    }

    /** Forgets the rows of a previous process's batches whose files are gone, then drops the entries. */
    suspend fun reconcile(): Set<Long> {
        val left = directory.listFiles().orEmpty().filter { it.name.substringBefore('.') !in live }
        val recorded = left.filter { it.name.endsWith(ENTRY_SUFFIX) }.flatMap(::load).toMap()
        val forgotten = if (recorded.isEmpty()) emptySet() else trackDeletion.forgetDeleted(recorded)
        left.forEach(File::delete)
        if (forgotten.isNotEmpty()) KitsuLog.i(TAG, "Forgot ${forgotten.size} tracks deleted after a process ended")
        return forgotten
    }

    private fun load(file: File): List<Pair<Long, String>> {
        val properties = try {
            Properties().apply { file.inputStream().use(::load) }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Unreadable delete entry ${file.name}", e, category = ErrorCategory.FILE_SYSTEM)
            return emptyList()
        }
        return properties.stringPropertyNames().mapNotNull { key ->
            key.toLongOrNull()?.let { it to properties.getProperty(key) }
        }
    }

    private fun entryOf(id: String) = File(directory, id + ENTRY_SUFFIX)

    private companion object {
        const val TAG = "DeleteJournal"
        const val JOURNAL_DIR = "delete_journal"
        const val ENTRY_SUFFIX = ".entry"
    }
}
