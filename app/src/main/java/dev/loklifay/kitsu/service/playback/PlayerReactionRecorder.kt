package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.service.InputEventLog
import dev.loklifay.kitsu.service.InputSource
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject

/**
 * Writes what the player did into the [InputEventLog], so the input monitor shows a press next to
 * its effect, and shows a pause that no press caused (a lost focus, a disconnect) for what it is.
 */
@UnstableApi
@ServiceScoped
class PlayerReactionRecorder @Inject constructor(private val log: InputEventLog) : PlaybackComponent {

    private var host: PlaybackHost? = null

    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            log.record(InputSource.PLAYER, if (playWhenReady) "PLAY" else "PAUSE", playWhenReadyReason(reason))
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            log.record(InputSource.PLAYER, "TRANSITION", transitionReason(reason))
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                log.record(InputSource.PLAYER, "SEEK", "${oldPosition.positionMs} → ${newPosition.positionMs} ms")
            }
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)
    }

    override fun detach() {
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
    }

    private fun playWhenReadyReason(reason: Int): String = when (reason) {
        Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "USER_REQUEST"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "AUDIO_BECOMING_NOISY"
        Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "REMOTE"
        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "END_OF_MEDIA_ITEM"
        Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG -> "SUPPRESSED_TOO_LONG"
        else -> "REASON_$reason"
    }

    private fun transitionReason(reason: Int): String = when (reason) {
        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "AUTO"
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "SEEK"
        Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "REPEAT"
        Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "PLAYLIST_CHANGED"
        else -> "REASON_$reason"
    }
}
