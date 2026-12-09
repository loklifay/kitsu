package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

/** How many heavy decodes may run at this moment. */
fun interface DecodeBudget {
    fun allowed(): Int
}

/** Up to [maxDecoders], and one while music plays or the phone is hot. */
class DeviceDecodeBudget @Inject constructor(@param:ApplicationContext private val context: Context) : DecodeBudget {
    override fun allowed(): Int {
        val playing = context.getSystemService(AudioManager::class.java)?.isMusicActive == true
        val hot = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0) >=
            PowerManager.THERMAL_STATUS_MODERATE
        return if (playing || hot) 1 else maxDecoders()
    }
}

/** Audio decoders are software on nearly every phone, so the bound is cores, not codec instances. */
fun maxDecoders(): Int = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, MAX_DECODERS)

private const val MAX_DECODERS = 4

/**
 * Process-wide slots for heavy decodes; playback, the playing track's waveform, silence analysis and re-encoding stay
 * outside. Waiting [Priority.USER] callers are served before [Priority.BACKGROUND] ones, each in arrival order.
 */
@Singleton
class DecodeAdmission @Inject constructor(private val budget: DecodeBudget) {

    enum class Priority { USER, BACKGROUND }

    private val lock = Any()
    private var busy = 0
    private val waiting = Priority.entries.map { ArrayDeque<CancellableContinuation<Unit>>() }

    /** The budget is read before every grant: a lowered limit holds back the next caller, not the running ones. */
    suspend fun <T> withSlot(priority: Priority, block: suspend () -> T): T {
        acquire(priority)
        try {
            return block()
        } finally {
            release()
        }
    }

    private suspend fun acquire(priority: Priority) {
        val limit = budget.allowed()
        suspendCancellableCoroutine { continuation ->
            val queue = waiting[priority.ordinal]
            continuation.invokeOnCancellation { synchronized(lock) { queue.remove(continuation) } }
            val granted = synchronized(lock) {
                queue.addLast(continuation)
                admit(limit)
            }
            granted.forEach(::grant)
        }
    }

    private fun release() {
        val limit = budget.allowed()
        val granted = synchronized(lock) {
            busy--
            admit(limit)
        }
        granted.forEach(::grant)
    }

    /** Takes waiters off the queues while there is room; call under [lock]. */
    private fun admit(limit: Int): List<CancellableContinuation<Unit>> = buildList {
        while (busy < limit) {
            val next = waiting.firstNotNullOfOrNull { it.removeFirstOrNull() } ?: break
            busy++
            add(next)
        }
    }

    // A waiter cancelled after its grant hands the slot straight back.
    private fun grant(continuation: CancellableContinuation<Unit>) {
        continuation.resume(Unit) { _, _, _ -> release() }
    }
}
