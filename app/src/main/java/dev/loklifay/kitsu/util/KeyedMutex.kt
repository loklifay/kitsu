package dev.loklifay.kitsu.util

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A lock is dropped only when its last holder or waiter is gone, or a new caller would run beside the holder. */
class KeyedMutex<K : Any> {

    private val locks = HashMap<K, Entry>()

    suspend fun <T> withLock(key: K, block: suspend () -> T): T {
        val entry = synchronized(locks) { locks.getOrPut(key, ::Entry).also { it.users++ } }
        try {
            return entry.mutex.withLock { block() }
        } finally {
            synchronized(locks) { if (--entry.users == 0) locks.remove(key) }
        }
    }

    private class Entry {
        val mutex = Mutex()
        var users = 0
    }
}
