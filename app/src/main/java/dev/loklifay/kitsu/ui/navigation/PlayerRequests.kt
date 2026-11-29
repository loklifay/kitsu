package dev.loklifay.kitsu.ui.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What a widget button, or the lyrics editor handing back, asked to open. */
enum class PlayerRequest { PLAYER, QUEUE, LYRICS }

/** Hand-off between the activity's intent and the app shell; replayed like [ShortcutNavigation]. */
object PlayerRequests {
    private val _requests = MutableSharedFlow<PlayerRequest>(replay = 1, extraBufferCapacity = 1)
    val requests: SharedFlow<PlayerRequest> = _requests.asSharedFlow()

    fun request(request: PlayerRequest) {
        _requests.tryEmit(request)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun consume() {
        _requests.resetReplayCache()
    }
}
