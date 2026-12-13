package dev.loklifay.kitsu.ui.viewmodels

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The lyrics screen's own writes, in order. The stored text lags behind the shown one between two writes,
 * so another writer's change is detected only when none is under way.
 */
class OwnLyricsWrites {

    private val running = MutableStateFlow(0)
    private val started = AtomicInteger()
    private val order = Mutex()

    suspend fun <T> run(write: suspend () -> T): T {
        // Before `started`, so a counted write is running or already done.
        running.update { it + 1 }
        started.incrementAndGet()
        try {
            return order.withLock { write() }
        } finally {
            running.update { it - 1 }
        }
    }

    /** Returns what [read] gives with no write under way from start to end. */
    suspend fun <T> readSettled(read: suspend () -> T): T {
        while (true) {
            val seen = started.get()
            running.first { it == 0 }
            val value = read()
            if (started.get() == seen) return value
        }
    }
}
