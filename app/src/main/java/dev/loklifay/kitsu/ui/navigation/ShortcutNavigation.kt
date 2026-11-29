package dev.loklifay.kitsu.ui.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** A playlist a launcher shortcut asked to open. */
data class PlaylistTarget(val playlistId: Long, val isSmart: Boolean)

/**
 * Hand-off between the activity's intent and the nav graph. Replay is 1 because the request
 * usually arrives before the NavHost is composed on a cold start.
 */
object ShortcutNavigation {
    private val _requests = MutableSharedFlow<PlaylistTarget>(replay = 1, extraBufferCapacity = 1)
    val requests: SharedFlow<PlaylistTarget> = _requests.asSharedFlow()

    fun request(target: PlaylistTarget) {
        _requests.tryEmit(target)
    }

    /** Called once the target has been navigated to, so a later recomposition does not repeat it. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun consume() {
        _requests.resetReplayCache()
    }
}
