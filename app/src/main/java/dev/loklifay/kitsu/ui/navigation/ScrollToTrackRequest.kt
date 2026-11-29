package dev.loklifay.kitsu.ui.navigation

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * A track the next screen should scroll to; the destination consumes it once, so reopening the list does not jump.
 */
object ScrollToTrackRequest {
    private val _pending = MutableStateFlow<Long?>(null)
    val pending: StateFlow<Long?> = _pending.asStateFlow()

    fun request(trackId: Long?) {
        _pending.value = trackId
    }

    fun consume() {
        _pending.value = null
    }
}

/**
 * Scrolls [listState] to the row of [trackId] when a request is pending. [trackIndex] is the position inside the
 * track list, not the lazy index: headers are derived from the measured count, so varying header sets work.
 */
@Composable
fun ScrollToRequestedTrack(
    listState: LazyListState,
    trackId: Long?,
    trackIndex: Int,
    trackCount: Int,
    onScroll: () -> Unit = {},
) {
    ScrollToRequestedTrack(
        trackId = trackId,
        trackIndex = trackIndex,
        trackCount = trackCount,
        totalItems = { listState.layoutInfo.totalItemsCount },
        scrollTo = { listState.animateScrollToItem(it) },
        onScroll = onScroll,
    )
}

/**
 * The same for any lazy layout: a grid, or a list with group headers between the tracks, where
 * [lazyIndexOf] maps the measured item count to the row's lazy index.
 */
@Composable
fun ScrollToRequestedTrack(
    trackId: Long?,
    trackIndex: Int,
    trackCount: Int,
    totalItems: () -> Int,
    scrollTo: suspend (Int) -> Unit,
    lazyIndexOf: (totalItems: Int) -> Int = { it - trackCount + trackIndex },
    onScroll: () -> Unit = {},
) {
    val pending by ScrollToTrackRequest.pending.collectAsStateWithLifecycle()
    val currentOnScroll by rememberUpdatedState(onScroll)
    val currentTotalItems by rememberUpdatedState(totalItems)
    val currentScrollTo by rememberUpdatedState(scrollTo)
    val currentLazyIndexOf by rememberUpdatedState(lazyIndexOf)
    LaunchedEffect(pending, trackId, trackIndex, trackCount) {
        val requested = pending != null && pending == trackId
        if (!requested || trackCount <= 0) return@LaunchedEffect
        if (trackIndex < 0) {
            // The loaded list lacks the track; drop the request so it does not fire on a later screen.
            ScrollToTrackRequest.consume()
            return@LaunchedEffect
        }
        val measured = snapshotFlow { currentTotalItems() }.first { it >= trackCount }
        currentScrollTo(currentLazyIndexOf(measured))
        ScrollToTrackRequest.consume()
        currentOnScroll()
    }
}
