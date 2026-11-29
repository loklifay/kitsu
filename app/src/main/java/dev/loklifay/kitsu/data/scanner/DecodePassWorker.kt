package dev.loklifay.kitsu.data.scanner

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.annotation.StringRes
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.util.KitsuLog
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A library-wide pass that decodes files; decoders pull items from a shared cursor. Decoder slots are shared by all
 * passes: at most the core count, and one while music plays or the phone is hot.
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
                        while (!isStopped && next.get() < total) {
                            if (DecodeSlots.tryAcquire(allowedDecoders())) {
                                val item = try {
                                    pending.getOrNull(next.getAndIncrement())
                                        ?.also { if (processOne(it)) found.incrementAndGet() }
                                } finally {
                                    DecodeSlots.release()
                                }
                                if (item != null) report(done.incrementAndGet(), found.get(), total)
                            } else {
                                delay(SLOT_RECHECK_MS)
                            }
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

    private fun allowedDecoders(): Int {
        val playing = appContext.getSystemService(AudioManager::class.java)?.isMusicActive == true
        val hot = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (appContext.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0) >=
            PowerManager.THERMAL_STATUS_MODERATE
        return if (playing || hot) 1 else maxDecoders()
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
        const val SLOT_RECHECK_MS = 2_000L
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

/** Audio decoders are software on nearly every phone, so the bound is cores, not codec instances. */
private fun maxDecoders(): Int = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, MAX_DECODERS)

private const val MAX_DECODERS = 4

/** The decoders busy across every pass in the process. */
private object DecodeSlots {
    private val busy = AtomicInteger(0)

    fun tryAcquire(limit: Int): Boolean {
        while (true) {
            val current = busy.get()
            if (current >= limit) return false
            if (busy.compareAndSet(current, current + 1)) return true
        }
    }

    fun release() {
        busy.decrementAndGet()
    }
}
