package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.domain.service.trim.ReplacedFiles
import dev.loklifay.kitsu.service.MediaItemMapper.trackId
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the [AbLoop]: back to A at B, and back to A from a seek before it. A loop ends when another
 * track starts (repeat-one keeps it) or when its file is rewritten, since its points belong to the old audio.
 */
@UnstableApi
@ServiceScoped
class AbLoopEnforcer @Inject constructor(
    private val loop: AbLoop,
    private val replacedFiles: ReplacedFiles,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var subscriptions: Job? = null
    private var watch: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val looped = loop.state.value.trackId ?: return
            if (mediaItem?.trackId() != looped) loop.clearFor(looped)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) = rewatch()
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)
        subscriptions = scope.launch {
            replacedFiles.events.onEach { loop.clearFor(it.trackId) }.launchIn(this)
            loop.state.map { it.isActive }.distinctUntilChanged().onEach { rewatch() }.launchIn(this)
        }
        // A loop set for a track that stopped playing while the service was gone is not this one's.
        host.sessionPlayer.currentMediaItem?.trackId().let { current ->
            loop.state.value.trackId?.takeIf { it != current }?.let(loop::clearFor)
        }
    }

    override fun detach() {
        subscriptions?.cancel()
        watch?.cancel()
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
    }

    private fun rewatch() {
        watch?.cancel()
        val player = host?.sessionPlayer ?: return
        if (!loop.state.value.isActive || !player.isPlaying) return
        watch = scope.launch {
            while (isActive) {
                keep(player)
                delay(TICK_MS)
            }
        }
    }

    private fun keep(player: Player) {
        val state = loop.state.value
        val pointA = state.pointAMs ?: return
        val pointB = state.pointBMs ?: return
        if (!state.isActive || player.currentMediaItem?.trackId() != state.trackId) return
        val position = player.currentPosition
        when {
            position >= minOf(pointB, player.lastCheckBeforeEnd()) -> {
                player.seekTo(pointA)
                loop.update { it.copy(loopCount = it.loopCount + 1) }
            }

            // A seek before A pulls back to A.
            position < pointA - LOOP_ENTRY_TOLERANCE_MS -> player.seekTo(pointA)
        }
    }

    /** A loop up to the track's end must turn back before the player moves on. */
    private fun Player.lastCheckBeforeEnd(): Long {
        val end = duration.takeIf { it != C.TIME_UNSET } ?: return Long.MAX_VALUE
        return end - (END_MARGIN_MS * playbackParameters.speed).toLong()
    }

    private companion object {
        /** Fine enough that B is overshot by a tenth of a second at most. */
        const val TICK_MS = 100L

        /** Two checks, so a late one still comes before the end. */
        const val END_MARGIN_MS = TICK_MS * 2

        /** Wide enough that the seek back to A is not itself read as "before A" on the next tick. */
        const val LOOP_ENTRY_TOLERANCE_MS = 300L
    }
}
