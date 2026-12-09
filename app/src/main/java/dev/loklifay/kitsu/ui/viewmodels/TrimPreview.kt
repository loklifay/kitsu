package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A player of its own that plays only what the edit keeps; a pause keeps its place, [positionMs] is -1 when none. */
class TrimPreview internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val pauseMain: () -> Unit,
    private val edit: () -> TrimEditorState,
) {
    private val _positionMs = MutableStateFlow(-1L)

    /** Ticks about 25 times a second while playing; read it in a leaf or a draw phase. */
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private var player: ExoPlayer? = null
    private var job: Job? = null

    /** While "listen to the joins" runs: the windows around each cut, and which one is playing. */
    private var joinWindows: List<LongRange> = emptyList()
    private var joinIndex = 0

    fun toggle() {
        if (_playing.value) pause() else start()
    }

    fun seekBy(deltaMs: Long) {
        val state = edit()
        place((_positionMs.value.takeIf { it >= 0 } ?: state.startMs) + deltaMs, state)
    }

    /** The playhead dragged or tapped on the waveform. */
    fun seekTo(positionMs: Long) = place(positionMs, edit())

    /** Held seek buttons: back to the kept start, or on to just before the kept end. */
    fun seekToEdge(forward: Boolean) {
        val state = edit()
        place(if (forward) state.endMs - END_LEAD_MS else state.startMs, state)
    }

    /** A couple of seconds either side of every cut, one after another, to hear whether it clicks. */
    fun playJoins() {
        val state = edit()
        val windows = state.cuts.sortedBy { it.first }.map { cut ->
            (cut.first - JOIN_LEAD_MS).coerceAtLeast(state.startMs)..(cut.last + JOIN_LEAD_MS).coerceAtMost(state.endMs)
        }
        if (windows.isEmpty()) return
        pause()
        joinWindows = windows
        joinIndex = 0
        _positionMs.value = windows.first().first
        start()
    }

    /**
     * Keeps the position inside the kept range as the edges move: before a new start it jumps to the start,
     * past a new end to just before it, so the new ending is heard.
     */
    fun followEdges() {
        val position = _positionMs.value
        if (position < 0) return
        val state = edit()
        when {
            position < state.startMs -> place(state.startMs, state)
            position >= state.endMs -> place(state.endMs - END_LEAD_MS, state)
        }
    }

    fun stop() {
        pause()
        _positionMs.value = -1
    }

    fun release() {
        stop()
        player?.release()
        player = null
    }

    private fun place(positionMs: Long, state: TrimEditorState) {
        val target = positionMs.coerceIn(state.startMs, (state.endMs - MIN_TAIL_MS).coerceAtLeast(state.startMs))
        _positionMs.value = target
        if (_playing.value) player?.seekTo(target)
    }

    private fun pause() {
        joinWindows = emptyList()
        job?.cancel()
        job = null
        player?.pause()
        _playing.value = false
    }

    private fun start() {
        val state = edit()
        val track = state.track ?: return
        pauseMain()
        val active = player ?: previewPlayer(context, onEnded = ::stop, onInterrupted = ::pause).also { player = it }
        active.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(track.filePath))))
        active.prepare()
        val cursor = _positionMs.value
        active.seekTo(if (cursor in state.startMs until state.endMs) cursor else state.startMs)
        active.play()
        _playing.value = true
        job = scope.launch {
            while (advance(active)) delay(TICK_MS)
            stop()
        }
    }

    /** One tick: jump a cut, move to the next join, or report that the kept stretch is over. */
    private fun advance(active: ExoPlayer): Boolean {
        val state = edit()
        val position = active.currentPosition
        _positionMs.value = position
        val inCut = state.cuts.firstOrNull { position in it }
        val window = joinWindows.getOrNull(joinIndex)
        return when {
            position >= state.endMs -> false

            inCut != null -> {
                active.seekTo(inCut.last)
                true
            }

            window != null && position >= window.last -> {
                joinIndex++
                joinWindows.getOrNull(joinIndex)?.let { next -> active.seekTo(next.first) } != null
            }

            else -> true
        }
    }

    private companion object {
        const val TICK_MS = 40L
        const val END_LEAD_MS = 2_000L
        const val JOIN_LEAD_MS = 2_000L
        const val MIN_TAIL_MS = 100L
    }
}
