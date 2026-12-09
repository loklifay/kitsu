package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import dev.loklifay.kitsu.domain.model.Track
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Which copy is being listened to, and whether it is playing right now. */
data class AuditionState(val trackId: Long? = null, val playing: Boolean = false)

/**
 * Plays one file on a player of its own, leaving the queue untouched, to tell copies apart by ear.
 * Starting pauses the main player, as the trim editor does.
 */
class FileAudition internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val pauseMain: () -> Unit,
) {
    private val _state = MutableStateFlow(AuditionState())
    val state: StateFlow<AuditionState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(0f)

    /** How far into the file, 0..1; ticks while playing, so only the playing row's bar reads it. */
    val progress: StateFlow<Float> = _progress.asStateFlow()

    private var player: ExoPlayer? = null
    private var ticker: Job? = null

    /** Plays [track], pauses it if it is the one playing, or resumes it where it was paused. */
    fun toggle(track: Track) {
        val current = _state.value
        val active = player ?: previewPlayer(context, onEnded = ::stop, onInterrupted = ::paused)
            .also { player = it }
        when {
            current.trackId == track.id && current.playing -> {
                active.pause()
                paused()
                return
            }

            current.trackId != track.id -> {
                active.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(track.filePath))))
                active.prepare()
                _state.value = AuditionState(trackId = track.id)
                _progress.value = 0f
            }
        }
        pauseMain()
        active.play()
        _state.value = _state.value.copy(playing = true)
        tick(active)
    }

    private fun paused() {
        ticker?.cancel()
        _state.value = _state.value.copy(playing = false)
    }

    fun seekTo(fraction: Float) {
        val active = player ?: return
        val duration = active.duration.takeIf { it > 0 } ?: return
        active.seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
        _progress.value = fraction.coerceIn(0f, 1f)
    }

    fun stop() {
        ticker?.cancel()
        player?.stop()
        _state.value = AuditionState()
        _progress.value = 0f
    }

    fun release() {
        ticker?.cancel()
        player?.release()
        player = null
    }

    private fun tick(active: ExoPlayer) {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                val duration = active.duration
                if (duration > 0) _progress.value = active.currentPosition.toFloat() / duration
                delay(TICK_MS)
            }
        }
    }

    private companion object {
        const val TICK_MS = 200L
    }
}
