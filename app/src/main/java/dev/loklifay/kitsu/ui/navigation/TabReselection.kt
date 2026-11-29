package dev.loklifay.kitsu.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * A tap on the open tab while its first screen shows; deeper in the tab the shell pops back instead and sends nothing.
 */
object TabReselection {
    private val _taps = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val taps: SharedFlow<String> = _taps.asSharedFlow()

    fun reselect(tabId: String) {
        _taps.tryEmit(tabId)
    }
}

/** Runs [onReselect] (typically `listState.animateScrollToItem(0)`) whenever tab [tabId] is tapped again. */
@Composable
fun OnTabReselected(tabId: String, onReselect: suspend () -> Unit) {
    val action by rememberUpdatedState(onReselect)
    LaunchedEffect(tabId) {
        TabReselection.taps.collect { tapped -> if (tapped == tabId) action() }
    }
}
