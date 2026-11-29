package dev.loklifay.kitsu.service

import android.content.ComponentName
import android.content.Context
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import java.util.concurrent.CancellationException

/**
 * Hands a short-lived controller to [onReady], or null when it could not connect. The caller releases it,
 * or passes the returned future to [MediaController.releaseFuture] if it may still be connecting.
 */
// Binding to a session fails in as many ways as connecting to one, and neither caller may crash.
@Suppress("TooGenericExceptionCaught")
internal fun connectToSession(
    context: Context,
    tag: String,
    onReady: (MediaController?) -> Unit,
): ListenableFuture<MediaController>? {
    val appContext = context.applicationContext
    val token = SessionToken(appContext, ComponentName(appContext, KitsuMediaService::class.java))
    val future = try {
        MediaController.Builder(appContext, token).buildAsync()
    } catch (e: Exception) {
        KitsuLog.e(tag, "Could not connect to the session", e, category = ErrorCategory.PLAYBACK)
        onReady(null)
        return null
    }
    future.addListener(
        {
            val controller = try {
                future.get()
            } catch (e: CancellationException) {
                KitsuLog.d(tag, "Session connection cancelled: ${e.message}")
                null
            } catch (e: Exception) {
                KitsuLog.e(tag, "Could not connect to the session", e, category = ErrorCategory.PLAYBACK)
                null
            }
            onReady(controller)
        },
        MoreExecutors.directExecutor(),
    )
    return future
}
