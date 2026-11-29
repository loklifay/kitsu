package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.domain.service.HapticService
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.service.playback.AbLoop
import dev.loklifay.kitsu.service.playback.AbRepeatState
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Sets the A–B loop of the playing track; the service keeps it (`AbLoopEnforcer`), with the screen closed too. */
@HiltViewModel
class AbRepeatViewModel @Inject constructor(
    private val playbackManager: PlaybackManager,
    private val hapticService: HapticService,
    private val loop: AbLoop,
) : ViewModel() {

    val state: StateFlow<AbRepeatState> = loop.state

    private val playing get() = playbackManager.playbackState.value

    fun setPointA(positionMs: Long? = null) {
        val trackId = playing.currentTrack?.id ?: return
        val pos = positionMs ?: playing.positionMs
        loop.update { AbRepeatState(trackId = trackId, pointAMs = pos) }
    }

    fun setPointB(positionMs: Long? = null) {
        val pos = positionMs ?: playing.positionMs
        loop.update { current ->
            val pointA = current.pointAMs ?: return@update current
            val (a, b) = if (pos > pointA) pointA to pos else pos to pointA
            current.copy(pointAMs = a, pointBMs = b, isActive = true, loopCount = 0)
        }
    }

    /**
     * Loops [startMs]..[endMs] of [trackId] as a zone bookmark describes it; a point starts a loop at A.
     * Ignored once another track plays.
     */
    fun loopRange(trackId: Long, startMs: Long, endMs: Long?) {
        if (playing.currentTrack?.id != trackId) return
        if (endMs == null || endMs <= startMs) {
            setPointA(startMs)
            return
        }
        loop.update { AbRepeatState(trackId = trackId, pointAMs = startMs, pointBMs = endMs, isActive = true) }
    }

    /** Moves A by [deltaMs], never past B. */
    fun nudgeA(deltaMs: Long) = loop.update { current ->
        val pointA = current.pointAMs ?: return@update current
        val ceiling = current.pointBMs?.minus(MIN_LOOP_MS) ?: Long.MAX_VALUE
        current.copy(pointAMs = (pointA + deltaMs).coerceIn(0L, ceiling.coerceAtLeast(0L)))
    }

    /** Moves B by [deltaMs], never before A. */
    fun nudgeB(deltaMs: Long) = loop.update { current ->
        val pointA = current.pointAMs ?: return@update current
        val pointB = current.pointBMs ?: return@update current
        current.copy(pointBMs = (pointB + deltaMs).coerceAtLeast(pointA + MIN_LOOP_MS))
    }

    fun clear() = loop.clear()

    /**
     * A long press on the progress bar steps the loop through mark A, mark B, clear.
     * [positionMs] is where the finger landed, not the playback position.
     */
    fun toggleAt(positionMs: Long) {
        hapticService.playerControl()
        val current = state.value
        when {
            current.pointAMs == null -> setPointA(positionMs)
            current.pointBMs == null -> setPointB(positionMs)
            else -> clear()
        }
    }

    private companion object {
        /** The shortest loop a nudge may leave, so A and B never meet. */
        const val MIN_LOOP_MS = 500L
    }
}
