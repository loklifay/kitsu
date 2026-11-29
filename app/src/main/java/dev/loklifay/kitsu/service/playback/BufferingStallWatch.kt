package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.service.MediaItemMapper.isRadioStation
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.playback.dsp.AudioSinkProbe
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Logs a local track that keeps buffering while it should play. The sink's own watch cannot see it because
 * ExoPlayer stops the renderers while buffering. Radio streams are left alone.
 */
@UnstableApi
@ServiceScoped
class BufferingStallWatch @Inject constructor(
    private val sinkProbe: AudioSinkProbe,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var player: ExoPlayer? = null
    private var job: Job? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) = refresh()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = refresh()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            cancel()
            refresh()
        }
    }

    override fun attach(host: PlaybackHost) {
        player = host.exoPlayer
        host.exoPlayer.addListener(listener)
        refresh()
    }

    override fun detach() {
        cancel()
        player?.removeListener(listener)
        player = null
    }

    private fun refresh() {
        val player = player ?: return
        val item = player.currentMediaItem
        val stuck = player.playbackState == Player.STATE_BUFFERING &&
            player.playWhenReady &&
            item != null &&
            !item.isRadioStation()
        if (!stuck) {
            cancel()
            return
        }
        // Kept after it reported, so one stall is logged once; leaving the buffering state clears it.
        if (job != null) return
        job = scope.launch {
            delay(STALL_MS)
            report(player)
        }
    }

    private fun cancel() {
        job?.cancel()
        job = null
    }

    private fun report(player: ExoPlayer) {
        val message = "Buffering for ${STALL_MS / MS_PER_SECOND} s while playing, at ${player.currentPosition} ms " +
            "(buffered to ${player.bufferedPosition} ms, loading=${player.isLoading}) of item " +
            "${player.currentMediaItem?.mediaId}; sink: ${sinkProbe.describe()}"
        KitsuLog.w(TAG, message, category = ErrorCategory.PLAYBACK)
    }

    private companion object {
        const val TAG = "BufferingStallWatch"
        const val STALL_MS = 5_000L
        const val MS_PER_SECOND = 1_000L
    }
}
