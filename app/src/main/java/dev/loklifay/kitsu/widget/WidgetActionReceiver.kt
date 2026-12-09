package dev.loklifay.kitsu.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.RepeatMode
import dev.loklifay.kitsu.service.connectToSession
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog

class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Constants.WIDGET_ACTION_PLAY_PAUSE -> executeMediaCommand(context) { it.playPause() }

            Constants.WIDGET_ACTION_NEXT -> executeMediaCommand(context) { it.seekToNext() }

            Constants.WIDGET_ACTION_PREVIOUS -> executeMediaCommand(context) { it.seekToPrevious() }

            Constants.WIDGET_ACTION_TOGGLE_SHUFFLE -> executeMediaCommand(context) {
                it.shuffleModeEnabled = !it.shuffleModeEnabled
            }

            Constants.WIDGET_ACTION_CYCLE_REPEAT -> executeMediaCommand(context) {
                it.repeatMode = RepeatMode.cycleMedia3RepeatMode(it.repeatMode)
            }

            Constants.WIDGET_ACTION_TOGGLE_FAVORITE -> executeMediaCommand(context) { ctrl ->
                ctrl.sendCustomCommand(
                    SessionCommand(Constants.CUSTOM_ACTION_TOGGLE_FAVORITE, Bundle.EMPTY),
                    Bundle.EMPTY,
                )
            }
        }
    }

    /** `onReceive` returns long before the controller connects, hence [goAsync]. */
    // A widget tap must not take the process down, whatever the command throws.
    @Suppress("TooGenericExceptionCaught")
    private fun executeMediaCommand(context: Context, command: (MediaController) -> Unit) {
        val pendingResult = goAsync()
        connectToSession(context, TAG) { controller ->
            try {
                controller?.let(command)
            } catch (e: Exception) {
                KitsuLog.e(TAG, "Widget command failed", e, category = ErrorCategory.PLAYBACK)
            } finally {
                controller?.release()
                pendingResult.finish()
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun MediaController.playPause() {
        Util.handlePlayPauseButtonAction(this)
    }

    private companion object {
        private const val TAG = "WidgetActionReceiver"
    }
}
