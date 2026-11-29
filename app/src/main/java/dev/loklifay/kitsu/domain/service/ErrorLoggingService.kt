package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.app.ShareCompat
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.BuildConfig
import dev.loklifay.kitsu.data.local.dao.ErrorLogDao
import dev.loklifay.kitsu.data.local.entity.ErrorLogEntity
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ErrorSeverity
import dev.loklifay.kitsu.domain.model.ExceptionMapper
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Stores warnings and errors in Room, exports them, and records fatal crashes. */
@Singleton
class ErrorLoggingService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val errorLogDao: ErrorLogDao,
    private val exceptionMapper: ExceptionMapper,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var defaultHandler: Thread.UncaughtExceptionHandler? = null

    private val deviceInfo: String by lazy {
        buildString {
            append("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            append(" | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            append(" | App ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        }
    }

    /** Called once from `Application.onCreate`. */
    fun installCrashHandler() {
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            logFatal(throwable, "UncaughtException on thread: ${thread.name}")
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    /**
     * Routes [KitsuLog] warnings and errors into this log. Called once, next to [installCrashHandler].
     */
    fun installLogSink() {
        KitsuLog.installSink { severity, category, tag, message, error ->
            log(severity, category, message, error, tag)
        }
    }

    private fun logFatal(throwable: Throwable, tag: String? = null) {
        val mapped = exceptionMapper.map(throwable)
        val entity = ErrorLogEntity(
            severity = ErrorSeverity.FATAL.name,
            category = mapped.category.name,
            message = mapped.message,
            stackTrace = throwable.stackTraceString(),
            tag = tag,
            deviceInfo = deviceInfo,
            appVersion = BuildConfig.VERSION_NAME,
            isFatal = true,
        )
        // File first: the process is about to die and the async DB insert will not finish.
        writeCrashToFile(entity)
        scope.launch {
            try {
                errorLogDao.insert(entity)
            } catch (_: Exception) {
                // already captured to file above
            }
        }
    }

    // The error logger itself must never throw.
    @Suppress("TooGenericExceptionCaught")
    private fun log(
        severity: ErrorSeverity,
        category: ErrorCategory,
        message: String,
        throwable: Throwable? = null,
        tag: String? = null,
    ) {
        val logTag = tag ?: "Kitsu/${category.name}"
        when (severity) {
            ErrorSeverity.DEBUG -> Log.d(logTag, message, throwable)
            ErrorSeverity.INFO -> Log.i(logTag, message, throwable)
            ErrorSeverity.WARNING -> Log.w(logTag, message, throwable)
            ErrorSeverity.ERROR, ErrorSeverity.FATAL -> Log.e(logTag, message, throwable)
        }

        // DEBUG and INFO live only in Logcat.
        if (severity == ErrorSeverity.DEBUG || severity == ErrorSeverity.INFO) return

        scope.launch {
            try {
                errorLogDao.insert(
                    ErrorLogEntity(
                        severity = severity.name,
                        category = category.name,
                        message = message,
                        stackTrace = throwable?.stackTraceString(),
                        tag = tag,
                        deviceInfo = deviceInfo,
                        appVersion = BuildConfig.VERSION_NAME,
                        isFatal = severity == ErrorSeverity.FATAL,
                    ),
                )
            } catch (e: Exception) {
                Log.e("ErrorLoggingService", "Failed to persist error log", e)
            }
        }
    }

    fun getLogCount(): Flow<Int> = errorLogDao.getCount()

    fun observeFiltered(severity: String?, category: String?, since: Long, glob: String?): Flow<List<ErrorLogEntity>> =
        errorLogDao.observeFiltered(severity, category, since, glob)

    fun observeSeverityCounts(): Flow<Map<String, Int>> =
        errorLogDao.observeSeverityCounts().map { counts -> counts.associate { it.name to it.count } }

    fun observeCategories(): Flow<List<String>> = errorLogDao.observeCategories()

    /** Writes recent logs to a text file and returns the share [Intent]. */
    suspend fun exportLogs(limit: Int = 500): Intent {
        val logs = errorLogDao.getRecent(limit)
        val dateFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
        val fileName = "kitsu_logs_${dateFormat.format(Date())}.txt"

        val logsDir = File(context.cacheDir, "logs").apply { mkdirs() }
        val file = File(logsDir, fileName)
        val externalRoot = externalRoot()

        withContext(Dispatchers.IO) {
            file.bufferedWriter().use { writer ->
                writer.appendLine("=== Kitsu Error Logs ===")
                writer.appendLine("Exported: ${Date()}")
                writer.appendLine("Device: $deviceInfo")
                writer.appendLine("Total entries: ${logs.size}")
                writer.appendLine("=".repeat(50))
                writer.appendLine()

                for (log in logs) {
                    writer.append(formatEntry(log, externalRoot))
                    writer.appendLine()
                }
            }
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )

        return ShareCompat.IntentBuilder(context)
            .setType("text/plain")
            .setSubject("Kitsu Error Logs — $fileName")
            .setStream(uri)
            .createChooserIntent()
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** One entry for the clipboard: the same entry an export writes, paths masked alike. */
    fun formatForCopy(log: ErrorLogEntity): String = buildString {
        appendLine("=== Kitsu Log Entry ===")
        log.deviceInfo?.let { appendLine("Device: $it") }
        append(formatEntry(log, externalRoot()))
    }

    private fun externalRoot(): String = Environment.getExternalStorageDirectory()?.absolutePath.orEmpty()

    suspend fun clearLogs() {
        errorLogDao.deleteAll()
        withContext(Dispatchers.IO) { crashDir().deleteRecursively() }
    }

    /**
     * Bounds the log by count as well as age: a device failing to read one folder all day can log thousands of entries.
     */
    suspend fun cleanupOldLogs(retentionDays: Int = RETENTION_DAYS) {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays.toLong())
        errorLogDao.deleteOlderThan(cutoff)
        errorLogDao.trimTo(MAX_ENTRIES)
        withContext(Dispatchers.IO) { trimCrashFiles(cutoff) }
    }

    /** Crash reports live beside the database, not in it, so retention must reach them too. */
    private fun trimCrashFiles(cutoff: Long) {
        val newestFirst = crashDir().listFiles()?.sortedByDescending { it.lastModified() } ?: return
        newestFirst.forEachIndexed { index, file ->
            if (index >= MAX_CRASH_FILES || file.lastModified() < cutoff) file.delete()
        }
    }

    private fun crashDir(): File = File(context.filesDir, "crashes")

    private fun Throwable.stackTraceString(): String {
        val sw = StringWriter()
        printStackTrace(PrintWriter(sw))

        val full = sw.toString()
        return if (full.length > 4000) full.take(4000) + "\n... (truncated)" else full
    }

    private fun writeCrashToFile(entity: ErrorLogEntity) {
        try {
            val file = File(crashDir().apply { mkdirs() }, "crash_${entity.timestamp}.txt")
            file.writeText(
                buildString {
                    appendLine("FATAL CRASH")
                    appendLine("Time: ${Date(entity.timestamp)}")
                    appendLine("Device: ${entity.deviceInfo}")
                    appendLine("Message: ${entity.message}")
                    appendLine("Stack: ${entity.stackTrace}")
                },
            )
        } catch (_: Exception) {}
    }

    internal companion object {
        /** An exported log leaves the device, and a full path names every folder the user keeps music in. */
        fun redactStoragePaths(text: String, externalRoot: String): String {
            val withoutRoot = if (externalRoot.isEmpty()) text else text.replace(externalRoot, STORAGE_PLACEHOLDER)
            return withoutRoot.replace(LEGACY_STORAGE_ROOT, STORAGE_PLACEHOLDER)
        }

        /** An entry as it leaves the device, however it leaves: exported in a file or copied alone. */
        fun formatEntry(log: ErrorLogEntity, externalRoot: String): String = buildString {
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(log.timestamp))
            appendLine("[$time] ${log.severity} | ${log.category}")
            appendLine("  ${redactStoragePaths(log.message, externalRoot)}")
            log.tag?.let { appendLine("  Tag: $it") }
            log.stackTrace?.let { trace ->
                appendLine("  Stack trace:")
                trace.lines().forEach { line -> appendLine("    ${redactStoragePaths(line, externalRoot)}") }
            }
        }

        private const val STORAGE_PLACEHOLDER = "<storage>"
        private const val LEGACY_STORAGE_ROOT = "/sdcard"

        private const val RETENTION_DAYS = 30

        /** Roughly a megabyte of text at the sizes these entries run to. */
        private const val MAX_ENTRIES = 2000

        /** A build that crash-loops writes one report per restart; the table's cap has a file twin. */
        private const val MAX_CRASH_FILES = 50
    }
}
