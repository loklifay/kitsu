package dev.loklifay.kitsu.ui.viewmodels

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch

/**
 * Runs [change] and its undo on [applicationScope], so both outlast the screen; [onDone] hears of it in this scope,
 * only after [change] finished, with an undo bound to the snapshot it returned. A null snapshot offers no undo.
 */
fun <S : Any> CoroutineScope.launchUndoable(
    applicationScope: CoroutineScope,
    change: suspend () -> S?,
    restore: suspend (S) -> Unit,
    onDone: (undo: () -> Unit) -> Unit,
) {
    val undo = startUndoable(applicationScope, change, restore)
    launch { undo.await()?.let(onDone) }
}

/**
 * Starts [change] on [applicationScope] at once; the result completes after it with the undo [launchUndoable]
 * hands on, or null. It never fails, so awaiting it in a screen's scope is safe.
 */
fun <S : Any> startUndoable(
    applicationScope: CoroutineScope,
    change: suspend () -> S?,
    restore: suspend (S) -> Unit,
): Deferred<(() -> Unit)?> {
    val undo = CompletableDeferred<(() -> Unit)?>()
    applicationScope.launch {
        // A failed change still reaches the application scope's handler; here it only means no undo.
        try {
            val taken = change()
            undo.complete(taken?.let { snapshot -> { applicationScope.launch { restore(snapshot) } } })
        } finally {
            undo.complete(null)
        }
    }
    return undo
}
