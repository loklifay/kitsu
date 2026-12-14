package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.domain.service.HapticService
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.service.playback.AbLoop
import dev.loklifay.kitsu.service.playback.AbRepeatState
import dev.loklifay.kitsu.service.playback.MIN_LOOP_MS
import dev.loklifay.kitsu.service.playback.loopWithin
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
        // A radio stream has id 0 and no stretch to repeat.
        val trackId = playing.currentTrack?.id?.takeIf { it != 0L } ?: return
        val pos = positionMs ?: playing.positionMs
        loop.update { AbRepeatState(trackId = trackId, pointAMs = pos) }
    }

    fun setPointB(positionMs: Long? = null) {
        val pos = positionMs ?: playing.positionMs
        loop.update { current ->
            val pointA = current.pointAMs ?: return@update current
            current.copy(loopCount = 0).looping(minOf(pointA, pos), maxOf(pointA, pos))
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
        loop.update { AbRepeatState(trackId = trackId).looping(startMs, endMs) }
    }

    /** Moves A by [deltaMs], never past B. */
    fun nudgeA(deltaMs: Long) = loop.update { current ->
        val pointA = current.pointAMs ?: return@update current
        val ceiling = current.pointBMs?.minus(MIN_LOOP_MS) ?: playing.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        current.copy(pointAMs = (pointA + deltaMs).coerceIn(0L, ceiling.coerceAtLeast(0L)))
    }

    /** Moves B by [deltaMs], clamped between A and the track's end. */
    fun nudgeB(deltaMs: Long) = loop.update { current ->
        val pointA = current.pointAMs ?: return@update current
        val pointB = current.pointBMs ?: return@update current
        current.looping(pointA, maxOf(pointB + deltaMs, pointA))
    }

    /** An active loop, or none on a track too short for one. */
    private fun AbRepeatState.looping(startMs: Long, endMs: Long): AbRepeatState {
        val range = loopWithin(startMs, endMs, playing.durationMs) ?: return AbRepeatState()
        return copy(pointAMs = range.first, pointBMs = range.last, isActive = true)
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
}
