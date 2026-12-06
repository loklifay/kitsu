package dev.loklifay.kitsu.service

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.RepeatMode
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.equalApartFromPosition
import dev.loklifay.kitsu.domain.model.isLibraryTrack
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.service.cast.CastRoutes
import dev.loklifay.kitsu.service.playback.isUnreadableSource
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

/**
 * The app's side of playback: owns the [MediaBrowser] connection to [KitsuMediaService] and turns UI intent into
 * session commands. Shuffle and repeat are set here but remembered in the service, which sees every mode change.
 */
@Singleton
class PlaybackManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val queues: QueueRepository,
    private val sources: QueueSourceRepository,
    private val externalMedia: ExternalMediaResolver,
    private val castRoutes: CastRoutes,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val trackRepository: TrackRepository,
) {
    private var browserFuture: ListenableFuture<MediaBrowser>? = null
    private var browser: MediaBrowser? = null

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main +
            CoroutineExceptionHandler { _, throwable ->
                KitsuLog.e(TAG, "coroutine failed", throwable, category = ErrorCategory.PLAYBACK)
            },
    )

    /** No replay: an event emitted while no UI collects is dropped. */
    private val _events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlaybackEvent> = _events.asSharedFlow()

    private val pendingActions = mutableListOf<PendingAction>()

    private val state = PlaybackStateSync(scope = scope, controller = { browser }, events = _events)

    val playbackState: StateFlow<PlaybackState> = state.playbackState

    /**
     * The same state with the position held still; the raw state ticks four times a second and would recompose wide
     * trees.
     */
    val uiState: StateFlow<PlaybackState> = playbackState
        .distinctUntilChanged(::equalApartFromPosition)
        .stateIn(scope, SharingStarted.Eagerly, playbackState.value)

    /** The position on its own, for the seek bars: read it in a leaf, or behind a deferred lambda. */
    val positionMs: StateFlow<Long> = playbackState
        .map { it.positionMs }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, playbackState.value.positionMs)

    /** The tracks that [seekToPreviousTrack] and [seekToNext] would move to, in playback order. */
    val queueNeighbours: StateFlow<QueueNeighbours> = state.queueNeighbours

    val queue = PlaybackQueueController(
        scope = scope,
        ioDispatcher = ioDispatcher,
        queues = queues,
        sources = sources,
        externalMedia = externalMedia,
        events = _events,
        controller = { browser },
        deferUntilConnected = { action ->
            pendingActions.add(action)
            connect()
        },
        // Read per call: the interface language can change while the process lives.
        unknownArtist = { context.getString(R.string.unknown_artist) },
        tracksById = trackRepository::getByIds,
        isCasting = castRoutes::isCasting,
    )

    init {
        // An unreadable source is also what the queue's own sweep detects.
        _events
            .onEach { event ->
                if (event is PlaybackEvent.PlayerError && isUnreadableSource(event.errorCode)) {
                    event.track?.let { queue.markUnavailable(it.id) }
                }
            }
            .launchIn(scope)
    }

    /** A no-op while a browser is alive; after the session died it rebuilds the connection. */
    fun connect() {
        if (browserFuture != null) return

        val sessionToken = SessionToken(context, ComponentName(context, KitsuMediaService::class.java))
        // Stored before the listener is attached: a synchronous failure runs the listener on this thread,
        // and a later assignment would put the dead future back.
        val future = MediaBrowser.Builder(context, sessionToken)
            .setListener(ConnectionListener())
            .buildAsync()
        browserFuture = future
        future.addListener({ onBrowserReady(future) }, MoreExecutors.directExecutor())
    }

    // Service dead, binder, timeout, a background start refused on Android 12+: all mean "no playback".
    @Suppress("TooGenericExceptionCaught")
    private fun onBrowserReady(future: ListenableFuture<MediaBrowser>) {
        try {
            browser = future.get()
            state.onConnected()
            val deferred = pendingActions.toList()
            pendingActions.clear()
            deferred.forEach { it.run() }
        } catch (e: Exception) {
            KitsuLog.e(TAG, "MediaBrowser connection failed", e, category = ErrorCategory.PLAYBACK)
            browser = null
            if (browserFuture === future) browserFuture = null
            dropPendingActions()
            _events.tryEmit(PlaybackEvent.ServiceUnavailable)
        }
    }

    /** Drops the controller and its state, on disconnect or a dead session: the queue lives in the service. */
    private fun releaseBrowser() {
        state.onDisconnected()
        browserFuture?.let { MediaBrowser.releaseFuture(it) }
        browserFuture = null
        browser = null
        dropPendingActions()
    }

    private fun dropPendingActions() {
        val dropped = pendingActions.toList()
        pendingActions.clear()
        dropped.forEach { it.drop() }
    }

    private inner class ConnectionListener : MediaBrowser.Listener {
        override fun onDisconnected(controller: MediaController) = releaseBrowser()

        override fun onCustomCommand(
            controller: MediaController,
            command: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (command.customAction == Constants.CUSTOM_ACTION_CAST_FORMAT_WARNING) {
                _events.tryEmit(PlaybackEvent.CastFormatUnsupported(args.getInt(Constants.EXTRA_UNSUPPORTED_COUNT)))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    fun play() {
        browser?.play()
    }

    fun pause() {
        browser?.pause()
    }

    /** Not `isPlaying`: it is false while buffering, which would turn a press of pause into a play. */
    @OptIn(UnstableApi::class)
    fun playPause() {
        browser?.let(Util::handlePlayPauseButtonAction)
    }

    fun stop() {
        browser?.stop()
    }

    /**
     * Stops and forgets the queue (swiping the mini-player away). The service does it because it also
     * drops the resume point, which a controller cannot do without racing the pause listener that writes it.
     */
    fun stopAndClear() {
        browser?.sendCustomCommand(SessionCommand(Constants.CUSTOM_ACTION_DISMISS, Bundle.EMPTY), Bundle.EMPTY)
    }

    /**
     * The current item and position, for consumers that follow the audio frame by frame. The controller
     * extrapolates the position between session updates; main thread only.
     */
    fun livePosition(): LivePosition? = browser?.takeIf { it.isConnected }?.let {
        LivePosition(mediaId = it.currentMediaItem?.mediaId, positionMs = it.currentPosition, isPlaying = it.isPlaying)
    }

    fun seekTo(positionMs: Long) {
        browser?.seekTo(positionMs)
        state.previewSeek(positionMs)
    }

    /** [index] is a timeline index, as [QueueEntry.timelineIndex] holds it. */
    fun seekTo(index: Int, positionMs: Long) {
        browser?.seekTo(index, positionMs)
    }

    fun seekToNext() {
        browser?.seekToNextMediaItem()
    }

    fun previewCrossfade() {
        browser?.sendCustomCommand(
            SessionCommand(Constants.CUSTOM_ACTION_PREVIEW_CROSSFADE, Bundle.EMPTY),
            Bundle.EMPTY,
        )
    }

    /** A press early in the track means "previous"; later on it means "start this one over". */
    fun seekToPrevious() {
        browser?.seekToPrevious()
    }

    /** Always leaves the current track, unlike [seekToPrevious] (a swipe never restarts). */
    fun seekToPreviousTrack() {
        browser?.seekToPreviousMediaItem()
    }

    /** The step is the rewind setting, applied by the service for every controller. */
    fun seekBack() {
        browser?.seekBack()
    }

    fun seekForward() {
        browser?.seekForward()
    }

    fun setPlaybackSpeed(speed: Float) {
        browser?.setPlaybackSpeed(speed)
    }

    fun setPlaybackParameters(speed: Float, pitch: Float) {
        browser?.playbackParameters = PlaybackParameters(speed, pitch)
    }

    fun setVolume(volume: Float) {
        browser?.volume = volume.coerceIn(0f, 1f)
    }

    fun toggleShuffle() {
        val ctrl = browser ?: return
        ctrl.shuffleModeEnabled = !ctrl.shuffleModeEnabled
    }

    fun cycleRepeatMode() {
        val ctrl = browser ?: return
        ctrl.repeatMode = RepeatMode.cycleMedia3RepeatMode(ctrl.repeatMode)
    }

    /** The service owns the database write; the state is flipped locally for instant feedback. */
    fun toggleFavorite() {
        val track: Track = playbackState.value.currentTrack?.takeIf { it.isLibraryTrack } ?: return
        state.applyFavoriteOverride(track.id, !track.isFavorite)
        browser?.sendCustomCommand(
            SessionCommand(Constants.CUSTOM_ACTION_TOGGLE_FAVORITE, Bundle.EMPTY),
            Bundle.EMPTY,
        )
    }

    private companion object {
        const val TAG = "PlaybackManager"
    }
}

/**
 * What plays before and after the current track. [next] can be null while [canSkipNext] is true:
 * endless shuffle picks the next track only once the skip is requested.
 */
data class QueueNeighbours(
    val previous: Track? = null,
    val next: Track? = null,
    val canSkipPrevious: Boolean = false,
    val canSkipNext: Boolean = false,
) {
    /**
     * True when the previous track now sits on the next side, i.e. a "previous" from the notification
     * or a widget. A two-track queue on repeat is ambiguous and reads as forward.
     */
    fun movedBackFrom(trackId: Long?): Boolean = trackId != null && previous?.id != trackId && next?.id == trackId
}

/** Transient playback feedback for the UI (toasts), unlike the persistent [PlaybackState]. */
sealed class PlaybackEvent {
    /** The playback service is not connected yet, so the input was dropped. */
    data object PlayerUnavailable : PlaybackEvent()

    data object ServiceUnavailable : PlaybackEvent()

    /** A track was skipped because its file could not be read. */
    data class TrackUnavailable(val track: Track, val reason: String) : PlaybackEvent()

    data class PlayerError(val track: Track?, val errorCode: Int, val message: String?) : PlaybackEvent()

    /** Casting started with [count] queued tracks the receiver has no decoder for. */
    data class CastFormatUnsupported(val count: Int) : PlaybackEvent()
}

data class LivePosition(val mediaId: String?, val positionMs: Long, val isPlaying: Boolean)
