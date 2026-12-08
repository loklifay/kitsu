package dev.loklifay.kitsu.domain.service

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The operations that rewrite the stored data wholesale; they run one at a time. */
sealed interface AppDataOperation {
    data object Import : AppDataOperation
    data object ResetPreferences : AppDataOperation
    data object ResetAll : AppDataOperation
}

/**
 * Runs imports and resets one after another, each from its first step to its last: a reset that
 * finished must not be followed by the rest of an import that started before it.
 */
@Singleton
class AppDataOperations @Inject constructor() {
    private val mutex = Mutex()
    private val _busy = MutableStateFlow<AppDataOperation?>(null)

    val busy: StateFlow<AppDataOperation?> = _busy.asStateFlow()

    /** Waits for the operations started before it; a call from inside a running one is part of it. */
    suspend fun <T> run(operation: AppDataOperation, block: suspend () -> T): T {
        if (currentCoroutineContext()[Held]?.owner === this) return block()
        return mutex.withLock {
            _busy.value = operation
            try {
                withContext(Held(this)) { block() }
            } finally {
                _busy.value = null
            }
        }
    }

    private class Held(val owner: AppDataOperations) : AbstractCoroutineContextElement(Held) {
        companion object Key : CoroutineContext.Key<Held>
    }
}
