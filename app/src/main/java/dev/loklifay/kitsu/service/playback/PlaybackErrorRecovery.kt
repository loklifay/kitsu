package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED
import androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject

/**
 * Steps over an unreadable file, since Media3 stops on the first source error. Only I/O errors are skipped,
 * and a run of failures stops the stepping, or a pulled card would spin the queue through in silence.
 */
@UnstableApi
@ServiceScoped
class PlaybackErrorRecovery @Inject constructor() : PlaybackComponent {

    private var host: PlaybackHost? = null

    private var skipsSinceLastPlayed = 0

    private val playerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            if (!isUnreadableSource(error.errorCode)) return
            val player = host?.sessionPlayer ?: return
            if (skipsSinceLastPlayed >= MAX_SKIPS_IN_A_ROW) return
            val next = nextIndex(player)
            if (next == C.INDEX_UNSET) return
            skipsSinceLastPlayed++
            // An error keeps playWhenReady, so prepare() alone resumes a playing queue and leaves a
            // paused one paused.
            player.seekToDefaultPosition(next)
            player.prepare()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) skipsSinceLastPlayed = 0
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)
    }

    override fun detach() {
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
        skipsSinceLastPlayed = 0
    }

    /** Repeating one track is the one mode to ignore here: it would offer the broken file again. */
    private fun nextIndex(player: Player): Int {
        val repeatMode = player.repeatMode.takeUnless { it == Player.REPEAT_MODE_ONE } ?: Player.REPEAT_MODE_OFF
        return player.currentTimeline.getNextWindowIndex(
            player.currentMediaItemIndex,
            repeatMode,
            player.shuffleModeEnabled,
        )
    }

    private companion object {
        /** Past this many failures without a note played, the error is the user's to see. */
        const val MAX_SKIPS_IN_A_ROW = 5
    }
}

/** Media3 numbers every "the source could not be read" error 2000-2999. */
fun isUnreadableSource(errorCode: Int): Boolean =
    errorCode in ERROR_CODE_IO_UNSPECIFIED until ERROR_CODE_PARSING_CONTAINER_MALFORMED
