package dev.loklifay.kitsu.service

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession

/**
 * The players and session [KitsuMediaService] owns. [exoPlayer] is the local one (effects, preloading, volume);
 * [sessionPlayer] is what everything above the session sees, so history and widgets follow it to Cast.
 */
@UnstableApi
class PlaybackHost(
    val exoPlayer: ExoPlayer,
    val endlessPlayer: EndlessShufflePlayer,
    val sessionPlayer: Player,
    val session: MediaLibrarySession,
)

/** A part of the service that needs the player; keep the [PlaybackHost] only between [attach] and [detach]. */
@UnstableApi
interface PlaybackComponent {

    fun attach(host: PlaybackHost)

    fun detach()
}
