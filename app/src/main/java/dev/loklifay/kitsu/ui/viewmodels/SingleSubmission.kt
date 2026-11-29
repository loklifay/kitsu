package dev.loklifay.kitsu.ui.viewmodels

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Guards a command against running twice at once; taken before the first suspension, released however the run ends. */
class SingleSubmission {
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Runs [block] in [scope] unless a run is still going; false when it was refused. */
    fun launchIn(scope: CoroutineScope, block: suspend () -> Unit): Boolean {
        if (!_busy.compareAndSet(expect = false, update = true)) return false
        scope.launch {
            try {
                block()
            } finally {
                _busy.value = false
            }
        }
        return true
    }
}
