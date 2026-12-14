package dev.loklifay.kitsu.service

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import dev.loklifay.kitsu.R

/** Play/pause from the shade, naming what is loaded so the tile says what it will act on. */
class PlayPauseTileService : SessionTileService() {

    override fun describe(tile: Tile, controller: MediaController?) {
        val playing = controller?.showsPause() == true
        val title = controller?.mediaMetadata?.title?.toString()
        tile.icon = Icon.createWithResource(
            this,
            if (playing) R.drawable.ic_tile_pause else R.drawable.ic_tile_play,
        )
        tile.label = getString(if (playing) R.string.tile_pause else R.string.tile_play)
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = title ?: getString(R.string.widget_no_track)
        }
    }

    @OptIn(UnstableApi::class)
    override fun act(controller: MediaController): Boolean {
        if (controller.mediaItemCount == 0) return false
        Util.handlePlayPauseButtonAction(controller)
        return true
    }
}

class NextTrackTileService : SessionTileService() {

    override fun describe(tile: Tile, controller: MediaController?) {
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_next)
        tile.label = getString(R.string.tile_next)
        tile.state = nextTileState(controller)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = controller?.mediaMetadata?.title?.toString() ?: getString(R.string.widget_no_track)
        }
    }

    override fun act(controller: MediaController): Boolean {
        if (!controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)) return false
        controller.seekToNext()
        return true
    }
}

/**
 * Active with nothing loaded: a tap then opens the app, and an unavailable tile takes no taps.
 * Reads the command because endless shuffle has a next track at the end of the order.
 */
internal fun nextTileState(player: Player?): Int = when {
    player == null || player.mediaItemCount == 0 -> Tile.STATE_INACTIVE
    player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) -> Tile.STATE_INACTIVE
    else -> Tile.STATE_UNAVAILABLE
}
