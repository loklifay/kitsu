package dev.loklifay.kitsu.service.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject

/**
 * The only writer of the local players' volume: the controller's request × focus duck × crossfade × ReplayGain
 * where no processor can apply it (offload). Each owner sets its own factor so they never undo each other.
 */
@UnstableApi
@ServiceScoped
class PlaybackVolume @Inject constructor() : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var primary: ExoPlayer? = null
    private var incoming: ExoPlayer? = null

    private var requested = 1f
    private var duck = 1f
    private var replayGain = 1f
    private var outgoingGain = 1f
    private var incomingGain = 0f

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.endlessPlayer.volumeRequests = {
            requested = it
            apply()
        }
        bind(host.exoPlayer)
    }

    override fun detach() {
        host?.endlessPlayer?.volumeRequests = null
        host = null
        primary = null
        incoming = null
    }

    internal fun bind(player: ExoPlayer) {
        primary = player
        apply()
    }

    fun duck(ducked: Boolean) {
        duck = if (ducked) DUCK_VOLUME else 1f
        apply()
    }

    /** Only attenuation: the volume cannot go above unity. */
    fun replayGain(factor: Float) {
        replayGain = factor.coerceIn(0f, 1f)
        apply()
    }

    fun startCrossfade(player: ExoPlayer) {
        incoming = player
        outgoingGain = 1f
        incomingGain = 0f
        apply()
    }

    fun crossfadeStep(outgoing: Float, incoming: Float) {
        outgoingGain = outgoing
        incomingGain = incoming
        apply()
    }

    fun endCrossfade() {
        incoming = null
        outgoingGain = 1f
        incomingGain = 0f
        apply()
    }

    private fun apply() {
        val base = requested * duck * replayGain
        primary?.volume = (base * outgoingGain).coerceIn(0f, 1f)
        incoming?.volume = (base * incomingGain).coerceIn(0f, 1f)
    }

    private companion object {
        const val DUCK_VOLUME = 0.2f
    }
}
