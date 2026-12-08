package dev.loklifay.kitsu.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.google.common.util.concurrent.ListenableFuture
import dev.loklifay.kitsu.MainActivity
import dev.loklifay.kitsu.util.AppLanguage

/**
 * Shared tile base. The controller is held while the shade is open: a tile must show the session state
 * before it is tapped.
 */
abstract class SessionTileService : TileService() {

    private var controller: MediaController? = null
    private var connecting: ListenableFuture<MediaController>? = null

    /** Identifies the connection in flight; the callback can run before [connecting] is even assigned. */
    private var attempt: Any? = null

    /** A tap that landed while the controller was still connecting; it runs once it is there. */
    private var clickPending = false

    /** Fills in the label, icon and state; called on connect and on every player change. */
    protected abstract fun describe(tile: Tile, controller: MediaController?)

    /** Runs on tap, once the session is there. Returns false to open the app instead. */
    protected abstract fun act(controller: MediaController): Boolean

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onStartListening() {
        super.onStartListening()
        withController { refresh() }
    }

    override fun onStopListening() {
        release()
        super.onStopListening()
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    override fun onClick() {
        if (attempt != null) {
            clickPending = true
            return
        }
        withController(::click)
    }

    private fun click(session: MediaController?) {
        if (session == null || !act(session)) openApp() else refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        describe(tile, controller)
        tile.updateTile()
    }

    private fun withController(block: (MediaController?) -> Unit) {
        controller?.let { return block(it) }
        if (attempt != null) return

        val current = Any()
        attempt = current
        val future = connectToSession(this, TAG) { session ->
            // Released while connecting: this controller belongs to nobody.
            if (attempt !== current) {
                session?.release()
                return@connectToSession
            }
            attempt = null
            connecting = null
            controller = session?.also { it.addListener(playerListener) }
            block(session)
            if (clickPending) {
                clickPending = false
                click(session)
            }
        }
        if (attempt === current) connecting = future
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private fun release() {
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
        connecting?.let(MediaController::releaseFuture)
        connecting = null
        attempt = null
        clickPending = false
    }

    /**
     * Nothing loaded, so there is nothing for the tile to toggle. Since Android 14 the intent
     * overload of `startActivityAndCollapse` throws.
     */
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE),
            )
        } else {
            @Suppress("DEPRECATION")
            @SuppressLint("StartActivityAndCollapseDeprecated") // the only overload below Android 14
            startActivityAndCollapse(intent)
        }
    }

    private companion object {
        const val TAG = "SessionTileService"
    }
}
