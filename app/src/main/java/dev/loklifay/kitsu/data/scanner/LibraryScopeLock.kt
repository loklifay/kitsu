package dev.loklifay.kitsu.data.scanner

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Held by a scan from reading the scope to its prune, and by changes to the paths the scope names;
 * a prune judging rows by pre-rename folders would delete every moved row.
 */
@Singleton
class LibraryScopeLock @Inject constructor() {
    private val mutex = Mutex()

    suspend fun <T> scanning(block: suspend () -> T): T = mutex.withLock { block() }

    /** When the lock is held, calls [stopScan] first, so the running scan gives way to [block]. */
    suspend fun <T> replacingScan(stopScan: () -> Unit, block: suspend () -> T): T {
        if (!mutex.tryLock()) {
            stopScan()
            mutex.lock()
        }
        try {
            return block()
        } finally {
            mutex.unlock()
        }
    }

    /** Returns null without running [block] while a scan is under way: the user retries, the rename never waits. */
    suspend fun <T> unlessScanning(block: suspend () -> T): T? {
        if (!mutex.tryLock()) return null
        try {
            return block()
        } finally {
            mutex.unlock()
        }
    }
}
