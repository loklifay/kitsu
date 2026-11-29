package dev.loklifay.kitsu.util

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** MusicBrainz's one-request-per-second limit, shared by every caller. */
@Singleton
class MusicBrainzThrottle @Inject constructor(private val clock: WallClock) {

    private val gate = Mutex()
    private var lastRequestMs = 0L

    suspend fun <T> throttled(block: suspend () -> T): T {
        gate.withLock {
            val sinceLast = clock.nowMs() - lastRequestMs
            if (sinceLast < INTERVAL_MS) delay(INTERVAL_MS - sinceLast)
            lastRequestMs = clock.nowMs()
        }
        return block()
    }

    private companion object {
        const val INTERVAL_MS = 1_100L
    }
}
