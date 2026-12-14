package dev.loklifay.kitsu.service

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaBrowser
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.PlaybackStatus
import dev.loklifay.kitsu.domain.model.RepeatMode
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.MediaItemMapper.isRadioStation
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.MediaItemMapper.toTrack
import dev.loklifay.kitsu.service.MediaItemMapper.withStreamTitle
import dev.loklifay.kitsu.service.playback.Favorite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Turns session events into the UI state. Listener callbacks post their sync through the scope instead of
 * running inline, so Media3's synchronous `setMediaItems` fan-out never has a collector touch Room mid-unwind.
 */
class PlaybackStateSync(
    private val scope: CoroutineScope,
    private val controller: () -> MediaBrowser?,
    private val events: MutableSharedFlow<PlaybackEvent>,
    private val favorite: StateFlow<Favorite?>,
) {

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _queueNeighbours = MutableStateFlow(QueueNeighbours())

    val queueNeighbours: StateFlow<QueueNeighbours> = _queueNeighbours.asStateFlow()

    private var positionUpdateJob: Job? = null

    /** Counts timeline changes so that a pure reorder still produces a distinguishable state. */
    private var timelineRevision = 0

    /** Counts track starts, including a repeat of the same one, which moves no index. */
    private var trackTransitions = 0

    private var queueEnds = 0

    private val playerListener = PlayerListener()

    init {
        scope.launch { favorite.filterNotNull().collect(::showFavorite) }
    }

    fun onConnected() {
        controller()?.addListener(playerListener)
        sync()
    }

    /**
     * The queue lives in the service, so once the controller is gone the UI must show nothing. The track
     * counters stay: "stop after N tracks" reads their growth across a reconnect.
     */
    fun onDisconnected() {
        positionUpdateJob?.cancel()
        positionUpdateJob = null
        _playbackState.value = PlaybackState(trackTransitions = trackTransitions, queueEnds = queueEnds)
        _queueNeighbours.value = QueueNeighbours()
    }

    fun sync() {
        val ctrl = controller() ?: return
        val track = extractCurrentTrack(ctrl)
        _playbackState.update {
            it.copy(
                playbackStatus = mapPlaybackStatus(ctrl),
                currentTrack = track,
                currentIndex = ctrl.currentMediaItemIndex,
                positionMs = ctrl.currentPosition.coerceAtLeast(0),
                // An unprepared player (a restored queue) answers TIME_UNSET; the item carries a length.
                durationMs = ctrl.duration.takeIf { it > 0 } ?: track?.duration ?: 0L,
                bufferedPositionMs = ctrl.bufferedPosition.coerceAtLeast(0),
                shuffleEnabled = ctrl.shuffleModeEnabled,
                repeatMode = RepeatMode.fromMedia3RepeatMode(ctrl.repeatMode),
                queueSize = ctrl.mediaItemCount,
                queueVersion = timelineRevision,
                trackTransitions = trackTransitions,
                queueEnds = queueEnds,
                playbackSpeed = ctrl.playbackParameters.speed,
                playbackPitch = ctrl.playbackParameters.pitch,
            )
        }
        _queueNeighbours.value = extractNeighbours(ctrl)
        retunePositionTicker()
    }

    /** Moves the reported position before the session confirms it, so the seek bar never lags. */
    fun previewSeek(positionMs: Long) {
        _playbackState.update { it.copy(positionMs = positionMs) }
    }

    private fun showFavorite(favorite: Favorite) = _playbackState.update { state ->
        val track = state.currentTrack?.takeIf { it.id == favorite.trackId } ?: return@update state
        state.copy(currentTrack = track.copy(isFavorite = favorite.isFavorite))
    }

    /**
     * `canSkipNext` follows the command rather than the index: endless shuffle keeps "next" available
     * past the end of the queue.
     */
    private fun extractNeighbours(ctrl: MediaBrowser): QueueNeighbours {
        // Endless shuffle goes round from the head of the order to its tail, which the timeline does not.
        val goesRound = ctrl.shuffleModeEnabled && ctrl.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        val previousIndex = ctrl.previousMediaItemIndex.takeIf { it != C.INDEX_UNSET }
            ?: if (goesRound) ctrl.currentTimeline.getLastWindowIndex(true) else C.INDEX_UNSET
        val nextIndex = ctrl.nextMediaItemIndex
        return QueueNeighbours(
            previous = previousIndex.takeIf { it != C.INDEX_UNSET }?.let { ctrl.getMediaItemAt(it).toTrack() },
            next = nextIndex.takeIf { it != C.INDEX_UNSET }?.let { ctrl.getMediaItemAt(it).toTrack() },
            canSkipPrevious = previousIndex != C.INDEX_UNSET &&
                ctrl.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM),
            canSkipNext = ctrl.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM),
        )
    }

    private fun mapPlaybackStatus(ctrl: MediaBrowser): PlaybackStatus = if (ctrl.playerError != null) {
        PlaybackStatus.ERROR
    } else {
        when (ctrl.playbackState) {
            Player.STATE_IDLE -> PlaybackStatus.IDLE

            // The intent, as Util.handlePlayPauseButtonAction reads it: the rebuffer after every seek
            // must not flash the play button and repaint the whole player.
            Player.STATE_BUFFERING, Player.STATE_READY ->
                if (ctrl.showsPause()) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED

            Player.STATE_ENDED -> PlaybackStatus.PAUSED

            else -> PlaybackStatus.IDLE
        }
    }

    private fun extractCurrentTrack(ctrl: MediaBrowser): Track? {
        val item = ctrl.currentMediaItem ?: return null
        val track = item.toTrack(
            durationMs = ctrl.duration.coerceAtLeast(0),
            favoriteOverride = favorite.value?.takeIf { it.trackId == item.libraryTrackId() }?.isFavorite,
        )
        // A stream's own metadata arrives after it starts, and the player merges it into this one.
        return if (item.isRadioStation()) track.withStreamTitle(ctrl.mediaMetadata.title) else track
    }

    /** Runs only while playing, so an idle process is not woken four times a second. */
    private fun retunePositionTicker() {
        if (controller()?.let { it.isConnected && it.isPlaying } != true) {
            positionUpdateJob?.cancel()
            positionUpdateJob = null
            return
        }
        if (positionUpdateJob?.isActive == true) return
        positionUpdateJob = scope.launch {
            while (isActive) {
                val ctrl = controller()?.takeIf { it.isConnected && it.isPlaying } ?: break
                _playbackState.update {
                    it.copy(
                        positionMs = ctrl.currentPosition.coerceAtLeast(0),
                        bufferedPositionMs = ctrl.bufferedPosition.coerceAtLeast(0),
                    )
                }
                delay(POSITION_UPDATE_INTERVAL_MS)
            }
        }
    }

    private inner class PlayerListener : Player.Listener {

        /** A track change is five callbacks in a row; one posted sync reads the state they all left. */
        private var syncPosted = false

        private fun postSync() {
            if (syncPosted) return
            syncPosted = true
            scope.launch {
                syncPosted = false
                sync()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) = postSync()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = postSync()

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) = postSync()

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = postSync()

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) queueEnds++
            postSync()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Replacing the queue is not a track being played; everything else is, repeats included.
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) trackTransitions++
            postSync()
        }

        /** How a stream announces the song it moved on to. */
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = postSync()

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = postSync()

        override fun onRepeatModeChanged(repeatMode: Int) = postSync()

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // A source update only fills in a duration; counting it would rebuild the queue on every track start.
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) timelineRevision++
            postSync()
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            // Read before the post: the service steps over an unreadable file, and by the time this
            // runs the current track can already be the next one.
            val failed = _playbackState.value.currentTrack
            scope.launch {
                if (error == null) {
                    sync()
                    return@launch
                }
                _playbackState.update {
                    it.copy(playbackStatus = PlaybackStatus.ERROR)
                }
                events.emit(
                    PlaybackEvent.PlayerError(
                        track = failed,
                        errorCode = error.errorCode,
                        message = error.message ?: error.errorCodeName,
                    ),
                )
            }
        }
    }

    private companion object {
        const val POSITION_UPDATE_INTERVAL_MS = 250L
    }
}
