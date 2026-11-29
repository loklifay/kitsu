package dev.loklifay.kitsu.domain.service

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.WallClock
import dev.loklifay.kitsu.util.hasAllFilesAccess
import dev.loklifay.kitsu.util.insertPending
import dev.loklifay.kitsu.util.writeAtomically
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where a backup ended up, or that it did not happen; the caller must not wipe anything on [Failure]. */
sealed interface BackupResult {
    data class Success(val location: String) : BackupResult
    data object Failure : BackupResult
}

/**
 * Writes a `.ks` backup into shared storage, because an app-private copy is lost with the app.
 */
@Singleton
class LocalBackupService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsExportService: SettingsExportService,
    private val wallClock: WallClock,
) {

    suspend fun writeBackup(): BackupResult = withContext(Dispatchers.IO) {
        val stamp = TIMESTAMP.format(Instant.ofEpochMilli(wallClock.nowMs()))
        val name = "kitsu-$stamp.${SettingsExportService.FILE_EXTENSION}"
        writeToDocumentsDirectory(name) ?: writeThroughMediaStore(name) ?: run {
            KitsuLog.w(TAG, "No writable location for a backup", category = ErrorCategory.FILE_SYSTEM)
            BackupResult.Failure
        }
    }

    /** Null when the directory is unreachable, so the caller can fall back to MediaStore. */
    private suspend fun writeToDocumentsDirectory(name: String): BackupResult? {
        if (!context.hasAllFilesAccess()) return null
        val documents = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val directory = File(documents, BACKUP_DIR)
        if (!directory.exists() && !directory.mkdirs()) return null

        val file = File(directory, name)
        val written = try {
            writeAtomically(file) { settingsExportService.exportToStream(it) }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Backup to ${file.path} failed", e, category = ErrorCategory.FILE_SYSTEM)
            false
        }
        return if (written) BackupResult.Success("${backupFolder()}/$name") else null
    }

    /**
     * Without all-files access the same folder is reachable only through MediaStore, and only from
     * API 29; below that the write permission is the only way in, and it was already refused.
     */
    private suspend fun writeThroughMediaStore(name: String): BackupResult? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null

        val values = ContentValues().apply {
            put(MediaStore.Files.FileColumns.DISPLAY_NAME, name)
            put(MediaStore.Files.FileColumns.MIME_TYPE, SettingsExportService.MIME_TYPE)
            put(MediaStore.Files.FileColumns.RELATIVE_PATH, backupFolder())
        }
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = context.insertPending(collection, values) { settingsExportService.exportToStream(it) }
        return uri?.let { BackupResult.Success("${backupFolder()}/$name") }
    }

    /** Read at call time, not at class init: `Environment` is a stub on the JVM test classpath. */
    private fun backupFolder(): String = "${Environment.DIRECTORY_DOCUMENTS}/$BACKUP_DIR"

    private companion object {
        const val TAG = "LocalBackup"
        const val BACKUP_DIR = "Kitsu"

        /** Sorts by name as it sorts by age, and survives a file manager that hides the clock. */
        val TIMESTAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault())
    }
}
