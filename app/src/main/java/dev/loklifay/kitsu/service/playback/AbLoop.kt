package dev.loklifay.kitsu.service.playback

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The A–B loop the player screen sets and [AbLoopEnforcer] keeps, process-wide so it holds with the screen
 * closed. Its points belong to [AbRepeatState.trackId]: another track, or a rewritten file, ends it.
 */
@Singleton
class AbLoop @Inject constructor() {

    private val _state = MutableStateFlow(AbRepeatState())
    val state: StateFlow<AbRepeatState> = _state.asStateFlow()

    fun update(transform: (AbRepeatState) -> AbRepeatState) = _state.update(transform)

    fun clear() {
        _state.value = AbRepeatState()
    }

    /** Clears the loop only if it still belongs to [trackId], so a newer one set meanwhile survives. */
    fun clearFor(trackId: Long) = _state.update { if (it.trackId == trackId) AbRepeatState() else it }
}

data class AbRepeatState(
    val trackId: Long? = null,
    val pointAMs: Long? = null,
    val pointBMs: Long? = null,
    val isActive: Boolean = false,
    val loopCount: Int = 0,
) {
    val hasPointA: Boolean get() = pointAMs != null
    val hasPointB: Boolean get() = pointBMs != null
}
