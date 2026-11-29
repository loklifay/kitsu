package dev.loklifay.kitsu.util

import android.content.Context
import dev.loklifay.kitsu.domain.model.ErrorCategory
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Track ids reach a worker through a file because WorkManager's input data stops at 10 KB; read once. */
object WorkerIdsFile {

    /** The file holding [ids] under the cache's [folder], or null when it could not be written. */
    suspend fun write(context: Context, folder: String, ids: Collection<Long>): File? = withContext(Dispatchers.IO) {
        val file = File(File(context.cacheDir, folder), "batch-${UUID.randomUUID()}.ids")
        try {
            file.parentFile?.mkdirs()
            file.writeText(ids.joinToString("\n"))
            file
        } catch (e: IOException) {
            KitsuLog.e(TAG, "Could not hand ${ids.size} tracks to a worker", e, category = ErrorCategory.FILE_SYSTEM)
            file.delete()
            null
        }
    }

    /** The ids, with the file deleted; null when it is gone because the batch already ran. */
    fun consume(file: File): List<Long>? {
        if (!file.isFile) return null
        val ids = file.readLines().mapNotNull { it.toLongOrNull() }
        file.delete()
        return ids
    }

    private const val TAG = "WorkerIdsFile"
}
