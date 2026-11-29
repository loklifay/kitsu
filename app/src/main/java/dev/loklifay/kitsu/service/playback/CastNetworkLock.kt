package dev.loklifay.kitsu.service.playback

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.WakeLockManager
import androidx.media3.common.util.WifiLockManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import javax.inject.Inject

/**
 * Keeps the phone reachable while a Cast device plays: the receiver fetches every track from
 * `CastMediaServer`, while the local player, whose wake mode would otherwise hold these locks, sits idle.
 */
@UnstableApi
@ServiceScoped
class CastNetworkLock @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val castCoordinator: CastCoordinator,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var wakeLock: WakeLockManager? = null
    private var wifiLock: WifiLockManager? = null

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = update(player)
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        // The player's own looper: Media3 keeps these binder calls off the main thread the same way.
        val looper = host.exoPlayer.playbackLooper
        wakeLock = WakeLockManager(context, looper, Clock.DEFAULT).apply { setEnabled(true) }
        wifiLock = WifiLockManager(context, looper, Clock.DEFAULT).apply { setEnabled(true) }
        host.sessionPlayer.addListener(playerListener)
        update(host.sessionPlayer)
    }

    override fun detach() {
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
        wakeLock?.setEnabled(false)
        wifiLock?.setEnabled(false)
        wakeLock = null
        wifiLock = null
    }

    private fun update(player: Player) {
        // Buffering counts: that is exactly when the receiver is fetching the next track.
        val stayAwake = castCoordinator.isCasting &&
            player.playWhenReady &&
            player.playbackState in AWAKE_STATES
        wakeLock?.setStayAwake(stayAwake)
        wifiLock?.setStayAwake(stayAwake)
    }

    private companion object {
        val AWAKE_STATES = setOf(Player.STATE_BUFFERING, Player.STATE_READY)
    }
}
