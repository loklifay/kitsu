package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.util.WallClock
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ApiWriteKind { LYRICS, TAGS }

/** A batch write under way: [done] of [total] items handled so far. */
data class ApiWriteProgress(val id: Long, val tokenName: String, val kind: ApiWriteKind, val done: Int, val total: Int)

/** What the public API's clients are doing, for the app to show: when each token last called, and batches running. */
@Singleton
class WifiApiActivity @Inject constructor(private val clock: WallClock) {

    private val nextId = AtomicLong()

    private val _lastUsed = MutableStateFlow<Map<String, Long>>(emptyMap())

    /** By token id; a token that never called is absent. */
    val lastUsed: StateFlow<Map<String, Long>> = _lastUsed.asStateFlow()

    private val _writes = MutableStateFlow<List<ApiWriteProgress>>(emptyList())
    val writes: StateFlow<List<ApiWriteProgress>> = _writes.asStateFlow()

    /** At most once per [TOUCH_STEP_MS] a token: an agent may call many times a second, the screen shows minutes. */
    fun touch(tokenId: String) {
        val now = clock.nowMs()
        val previous = _lastUsed.value[tokenId]
        if (previous != null && now - previous < TOUCH_STEP_MS) return
        _lastUsed.update { it + (tokenId to now) }
    }

    /** Shown for as long as [write] runs, failed or not; [write] reports each handled item through its argument. */
    suspend fun <T> track(
        token: ApiToken,
        kind: ApiWriteKind,
        total: Int,
        write: suspend (onItem: () -> Unit) -> T,
    ): T {
        val id = nextId.incrementAndGet()
        _writes.update { it + ApiWriteProgress(id, token.name, kind, 0, total) }
        try {
            return write {
                _writes.update { writes -> writes.map { if (it.id == id) it.copy(done = it.done + 1) else it } }
            }
        } finally {
            _writes.update { writes -> writes.filterNot { it.id == id } }
        }
    }

    fun clear() {
        _lastUsed.value = emptyMap()
        _writes.value = emptyList()
    }

    private companion object {
        const val TOUCH_STEP_MS = 1_000L
    }
}
