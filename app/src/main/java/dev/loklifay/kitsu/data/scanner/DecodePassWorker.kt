package dev.loklifay.kitsu.data.scanner

import android.content.Context
import androidx.annotation.StringRes
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.DecodeAdmission
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.maxDecoders
import dev.loklifay.kitsu.util.KitsuLog
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * A library-wide pass that decodes files; workers pull items from a shared cursor. Each decode in [process] waits
 * for a [DecodeAdmission] slot, so the passes and the user's own requests share one decoder limit.
 */
abstract class DecodePassWorker<T>(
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

    protected abstract suspend fun pending(): List<T>

    /** True when the item produced something; a throw skips just this item. */
    protected abstract suspend fun process(item: T): Boolean

    protected abstract fun nameOf(item: T): String

    // Guards the pass as a whole; a failing item is handled in processOne.
    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        appContext.createWorkerProgressChannel(channelId, channelNameRes)

        val pending = pending()
        val total = pending.size
        if (total == 0) {
            progress.finish(kind)
            return Result.success()
        }

        progress.start(kind, total)
        val next = AtomicInteger(0)
        val done = AtomicInteger(0)
        val found = AtomicInteger(0)
        return try {
            trySetForeground(foregroundInfo(0, total), tag)
            coroutineScope {
                repeat(maxDecoders()) {
                    launch {
                        while (!isStopped) {
                            val item = pending.getOrNull(next.getAndIncrement()) ?: break
                            if (processOne(item)) found.incrementAndGet()
                            report(done.incrementAndGet(), found.get(), total)
                        }
                    }
                }
            }
            if (!isStopped) progress.complete(kind, found.get())
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KitsuLog.e(tag, "Decode pass failed", e, category = ErrorCategory.SCANNER)
            Result.failure()
        } finally {
            progress.finish(kind)
        }
    }

    /** A failing item is skipped and does not fail the pass. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun processOne(item: T): Boolean = try {
        process(item)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        KitsuLog.w(tag, "Skipped ${nameOf(item)}", e, category = ErrorCategory.SCANNER)
        false
    }

    private suspend fun report(done: Int, found: Int, total: Int) {
        progress.update(kind, done, found)
        if (done % NOTIFY_EVERY == 0 || done == total) {
            trySetForeground(foregroundInfo(done, total), tag, quiet = true)
        }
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
        const val NOTIFY_EVERY = 5
    }
}

/** The active queue's items first (they play next), then the rest in library order. */
internal fun <T, K> queueFirst(items: List<T>, queuedKeys: List<K>, key: (T) -> K): List<T> {
    val order = queuedKeys.withIndex().reversed().associate { (index, queued) -> queued to index }
    val (queued, rest) = items.partition { key(it) in order }
    return queued.distinctBy(key).sortedBy { order.getValue(key(it)) } + rest
}

internal fun queueFirst(libraryPaths: List<String>, queuedPaths: List<String>): List<String> =
    queueFirst(libraryPaths, queuedPaths) { it }
