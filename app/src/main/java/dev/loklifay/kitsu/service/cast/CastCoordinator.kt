package dev.loklifay.kitsu.service.cast

import android.content.Context
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlayerTransferState
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Owns Cast availability, the local/Cast player switch and the lifetime of [CastMediaServer], which starts
 * on `onSessionStarting` so the converter always has a URL to hand out.
 */
@UnstableApi
@ServiceScoped
class CastCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val mediaServer: CastMediaServer,
    private val documents: CastDocuments,
) {
    private var sessionPlayer: ReceiverClippingPlayer? = null
    private var remotePlayer: RemoteCastPlayer? = null
    private var feeder: CastQueueFeeder? = null
    private var castContext: CastContext? = null

    private val _sessionStarted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits once per Cast session, when the device is connected and the queue is about to move. */
    val sessionStarted: SharedFlow<Unit> = _sessionStarted.asSharedFlow()

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            if (!mediaServer.start()) {
                KitsuLog.w(
                    TAG,
                    "No LAN address — the Cast device cannot reach us",
                    category = ErrorCategory.PLAYBACK,
                )
            }
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            _sessionStarted.tryEmit(Unit)
        }
        override fun onSessionStartFailed(session: CastSession, error: Int) = mediaServer.stop()
        override fun onSessionEnding(session: CastSession) = Unit
        override fun onSessionEnded(session: CastSession, error: Int) = mediaServer.stop()
        override fun onSessionResuming(session: CastSession, sessionId: String) {
            mediaServer.start()
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = Unit
        override fun onSessionResumeFailed(session: CastSession, error: Int) = mediaServer.stop()
        override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
    }

    /** Asked of the Cast session like `CastPlayer`: the local player turns remote to take the volume keys. */
    val isCasting: Boolean
        get() = remotePlayer?.isCastSessionAvailable == true

    /** Returns [localPlayer] unchanged when Cast is unavailable. Main thread only, as the Cast SDK requires. */
    // Any Cast SDK failure degrades to local playback.
    @Suppress("TooGenericExceptionCaught")
    fun wrap(localPlayer: Player): Player {
        if (!context.hasPlayServices()) return localPlayer

        return try {
            val sharedContext = CastContext.getSharedInstance(context)
            sharedContext.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
            castContext = sharedContext

            val remote = RemoteCastPlayer.Builder(context)
                .setMediaItemConverter(CastMediaItemConverter(mediaServer))
                .build()
            remotePlayer = remote
            feeder = CastQueueFeeder(remote).also(remote::addListener)

            val castPlayer = CastPlayer.Builder(context)
                .setLocalPlayer(localPlayer)
                .setRemotePlayer(remote)
                .setTransferCallback(::transfer)
                .build()
            ReceiverClippingPlayer(castPlayer) { isCasting }.also { sessionPlayer = it }
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Cast is unavailable; staying on local playback", e, category = ErrorCategory.PLAYBACK)
            localPlayer
        }
    }

    /** [items] as the receiver should be loaded with them: all of them locally, a window while casting. */
    fun windowed(items: List<MediaItem>, startIndex: Int): CastWindow {
        val feeder = feeder?.takeIf { isCasting } ?: return CastWindow(items, startIndex)
        return feeder.window(items, startIndex)
    }

    fun addition(items: List<MediaItem>): List<MediaItem> {
        val feeder = feeder?.takeIf { isCasting } ?: return items
        return feeder.addition(items)
    }

    /**
     * The receiver gets the queue as a window and returns it whole.
     * Its position is in the file's time, so clips are mapped both ways.
     */
    private fun transfer(from: Player, to: Player) {
        val feeder = feeder
        if (feeder == null || to !== remotePlayer) {
            val received = List(from.mediaItemCount, from::getMediaItemAt)
            val queue = feeder?.whole(received, from.currentMediaItemIndex)
                ?: CastWindow(received, from.currentMediaItemIndex)
            feeder?.clear()
            CastPlayer.TransferCallback.DEFAULT.transferState(ReturningPlayer(from, queue), to)
            return
        }
        val state = PlayerTransferState.fromPlayer(from)
        val window = feeder.window(
            state.mediaItems,
            state.currentMediaItemIndex.coerceAtLeast(0),
            state.currentPosition,
        )
        val clip = window.items.getOrNull(window.startIndex)?.let(ClipSpan::of)
        state.buildUpon()
            .setMediaItems(window.items)
            .setCurrentMediaItemIndex(window.startIndex)
            .setCurrentPosition(clip?.imagePositionMs(state.currentPosition) ?: state.currentPosition)
            .build()
            .setToPlayer(to)
    }

    /** The receiver with the whole [queue] and the position in the item's own time. */
    private class ReturningPlayer(private val receiver: Player, private val queue: CastWindow) :
        ForwardingPlayer(receiver) {
        override fun getMediaItemCount(): Int = queue.items.size

        override fun getMediaItemAt(index: Int): MediaItem = queue.items[index]

        override fun getCurrentMediaItemIndex(): Int = queue.startIndex

        override fun getCurrentPosition(): Long {
            queue.positionMs?.let { return it }
            val positionMs = receiver.currentPosition
            return receiverClip(receiver.currentTimeline, receiver.currentMediaItemIndex)
                ?.trackPositionMs(positionMs) ?: positionMs
        }
    }

    /** Blocking: it can read the codec from the file. */
    fun canPlay(source: CastSource): Boolean = when (source) {
        is CastSource.LocalFile -> castCanPlay(source.file)
        is CastSource.Document -> castCanPlay(source, documents)
    }

    /** Releases the remote half only: the local player belongs to the service, which releases it. */
    @Suppress("TooGenericExceptionCaught")
    fun release() {
        try {
            castContext?.sessionManager?.removeSessionManagerListener(sessionListener, CastSession::class.java)
            remotePlayer?.release()
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Failed to release the Cast player", e, category = ErrorCategory.PLAYBACK)
        }
        sessionPlayer?.detach()
        castContext = null
        sessionPlayer = null
        remotePlayer = null
        feeder = null
        mediaServer.stop()
    }

    private companion object {
        const val TAG = "CastCoordinator"
    }
}
