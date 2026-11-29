package dev.loklifay.kitsu.data.scanner

import android.content.Context
import androidx.annotation.StringRes
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.coroutines.CancellationException

/**
 * A pass over library rows missing data a remote source can supply, one item at a time (MusicBrainz allows one
 * request per second). [S] is read from the settings once; null skips the pass.
 */
abstract class LibraryFetchPassWorker<T, S : Any>(
    private val appContext: Context,
    params: WorkerParameters,
    private val progress: LibraryPassProgress,
) : CoroutineWorker(appContext, params) {

    protected abstract val tag: String
    protected abstract val kind: LibraryPassProgress.Kind
    protected abstract val notificationId: Int
    protected abstract val channelId: String

    @get:StringRes
    protected abstract val channelNameRes: Int

    @get:StringRes
    protected abstract val titleRes: Int

    @get:StringRes
    protected abstract val progressRes: Int

    // One summary per pass: a source that fails for one item usually fails for all of them.
    private var failures = 0
    private var lastFailure: Exception? = null

    protected abstract suspend fun passSettings(): S?

    protected abstract suspend fun pending(): List<T>

    /** True when something was found and stored. */
    protected abstract suspend fun fetch(item: T, settings: S): Boolean

    protected abstract fun nameOf(item: T): String

    // Guards the pass as a whole; a failing item is handled in fetchOne.
    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        val settings = passSettings() ?: return Result.success()

        appContext.createWorkerProgressChannel(channelId, channelNameRes)

        val pending = pending()
        val total = pending.size
        if (total == 0) {
            progress.finish(kind)
            return Result.success()
        }

        progress.start(kind, total)
        var done = 0
        var found = 0
        return try {
            trySetForeground(foregroundInfo(0, total), tag)
            for (item in pending) {
                if (isStopped) break
                if (fetchOne(item, settings)) found++
                done++
                progress.update(kind, done, found)
                if (done % NOTIFY_EVERY == 0 || done == total) {
                    trySetForeground(foregroundInfo(done, total), tag, quiet = true)
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KitsuLog.e(tag, "Library fetch pass failed", e, category = ErrorCategory.SCANNER)
            Result.failure()
        } finally {
            progress.finish(kind)
            lastFailure?.let {
                val message = "Nothing fetched for $failures of $total items; the last failure:"
                KitsuLog.w(tag, message, it, ErrorCategory.SCANNER)
            }
        }
    }

    /** A failing item is skipped and does not end the pass. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun fetchOne(item: T, settings: S): Boolean = try {
        fetch(item, settings)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        KitsuLog.d(tag, "Nothing fetched for ${nameOf(item)}: $e")
        failures++
        lastFailure = e
        false
    }

    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo = appContext.workerProgressForegroundInfo(
        channelId = channelId,
        notificationId = notificationId,
        titleRes = titleRes,
        progressRes = progressRes,
        done = done,
        total = total,
    )

    private companion object {
        const val NOTIFY_EVERY = 3
    }
}
