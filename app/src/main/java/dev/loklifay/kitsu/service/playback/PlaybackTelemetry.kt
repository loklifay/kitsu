package dev.loklifay.kitsu.service.playback

import android.database.sqlite.SQLiteException
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.PrivacyPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackStatsDao
import dev.loklifay.kitsu.data.local.entity.PlaybackHistoryEntity
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Writes history, play counts and resume positions, honouring privacy here because a row never written cannot leak.
 * [ListeningTimer] attaches first, so the outgoing listen is closed before these callbacks run.
 */
@UnstableApi
@ServiceScoped
class PlaybackTelemetry @Inject constructor(
    private val trackDao: TrackDao,
    private val trackStatsDao: TrackStatsDao,
    private val playbackHistoryDao: PlaybackHistoryDao,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val listeningTimer: ListeningTimer,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
    @param:ApplicationScope private val writeScope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null

    private var playbackPrefs = PlaybackPreferences()

    private var restoreJob: Job? = null

    /** Set by a pause in the current track; its resume point then follows seeks made while paused. */
    private var pausedHere = false

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            pausedHere = false
            record(listeningTimer.lastListen)
            // A repeat starts the track over: its resume point is a pause it has just played past.
            if (mediaItem != null && reason !in IGNORES_RESUME_POINT) {
                // A queue loaded at its own position overrides the track's resume point.
                val placed = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                    (host?.sessionPlayer?.currentPosition ?: 0L) > 0L
                mediaItem.libraryTrackId()?.let { restoreSavedPosition(it, placed) }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) record(listeningTimer.lastListen)
        }

        // Not isPlaying: the buffering after a skip would leave a resume point a few milliseconds into the new track.
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            pausedHere = !playWhenReady
            if (!playWhenReady) saveCurrentPosition()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason != Player.DISCONTINUITY_REASON_SEEK) return
            if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex) return
            // The skip past leading silence never seeks to the start.
            val toStart = newPosition.positionMs == 0L && host?.sessionPlayer?.playWhenReady == false
            if (pausedHere || toStart) moveResumePoint()
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)

        scope.launch {
            userPreferencesRepository.privacyPreferences.collect {
                listeningTimer.permissions = ListenPermissions(recordsHistory(it), recordsStatistics(it))
            }
        }
        scope.launch {
            userPreferencesRepository.playbackPreferences.collect { playbackPrefs = it }
        }
    }

    /** The listen in progress ends with the service; no player event is coming to close it. */
    override fun detach() {
        record(listeningTimer.current())
        restoreJob?.cancel()
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
    }

    /** Called before a deliberate stop, where the pause listener would fire too late to be useful. */
    fun saveCurrentPosition() {
        val player = host?.sessionPlayer ?: return
        val trackId = player.currentMediaItem?.libraryTrackId() ?: return
        val position = player.currentPosition
        if (player.isWorthResuming()) {
            write("resume point", trackId) { trackStatsDao.updateSavedPosition(trackId, position) }
        }
    }

    /** A seek to the start or the end clears the resume point. */
    private fun moveResumePoint() {
        val player = host?.sessionPlayer ?: return
        if (player.isWorthResuming()) return saveCurrentPosition()
        val trackId = player.currentMediaItem?.libraryTrackId() ?: return
        write("resume point", trackId) { trackStatsDao.clearSavedPosition(trackId) }
    }

    private fun Player.isWorthResuming(): Boolean = currentPosition > 0 &&
        playbackState != Player.STATE_ENDED &&
        !isAtEndOfTrack(currentPosition, duration) &&
        remembersPosition(playbackPrefs.rememberPosition, duration)

    private fun record(listen: ListeningTimer.Listen?) {
        if (listen == null || listen.trackId <= 0L) return
        recordHistory(listen)
        countPlay(listen)
        // A track heard to its end is finished, whatever pause it went through on the way.
        if (listen.completed) {
            write("resume point", listen.trackId) { trackStatsDao.clearSavedPosition(listen.trackId) }
        }
    }

    /**
     * One row serves both settings and marks which of the two it belongs to; with both off none is written.
     * [MIN_HISTORY_PLAY_MS] applies to skips only, so a short track heard through counts.
     */
    private fun recordHistory(listen: ListeningTimer.Listen) {
        val (inHistory, inStatistics) = listen.permissions
        if (!inHistory && !inStatistics) return
        if (!listen.heard && listen.playedMs < MIN_HISTORY_PLAY_MS) return

        write("history", listen.trackId) {
            playbackHistoryDao.insert(
                PlaybackHistoryEntity(
                    trackId = listen.trackId,
                    playedAt = listen.startedAtMs,
                    durationPlayed = listen.playedMs,
                    completedPlayback = listen.completed,
                    heard = listen.heard,
                    inHistory = inHistory,
                    inStatistics = inStatistics,
                ),
            )
        }
    }

    /** A play is a track that was heard, not one that was started: a skip must not top the charts. */
    private fun countPlay(listen: ListeningTimer.Listen) {
        if (!listen.heard || !listen.permissions.statistics) return
        write("play count", listen.trackId) { trackStatsDao.incrementPlayCount(listen.trackId, listen.startedAtMs) }
    }

    /** The row can be gone (the track was deleted mid-play), and its foreign key then refuses the write. */
    private fun write(what: String, trackId: Long, block: suspend () -> Unit) {
        writeScope.launch(ioDispatcher) {
            try {
                block()
            } catch (e: SQLiteException) {
                KitsuLog.w(TAG, "$what skipped for track $trackId", e, ErrorCategory.PLAYBACK)
            }
        }
    }

    /**
     * Reads off the main thread and applies on it, only to the track it was read for.
     * For a track [placed] by its queue the saved point is only cleared.
     */
    private fun restoreSavedPosition(trackId: Long, placed: Boolean) {
        restoreJob?.cancel()
        if (playbackPrefs.rememberPosition == POSITION_MEMORY_OFF) return

        restoreJob = scope.launch {
            val savedPosition = withContext(ioDispatcher) {
                val entity = trackDao.getTrackById(trackId) ?: return@withContext 0L
                val saved = trackStatsDao.getByTrackId(trackId)?.savedPosition ?: 0L
                saved.takeIf { remembersPosition(playbackPrefs.rememberPosition, entity.duration) } ?: 0L
            }
            if (savedPosition <= 0) return@launch
            val player = host?.sessionPlayer ?: return@launch
            if (player.currentMediaItem?.libraryTrackId() != trackId) return@launch
            // Forward only: the track may have played on during the read.
            if (!placed && savedPosition > player.currentPosition) player.seekTo(savedPosition)
            write("resume point", trackId) { trackStatsDao.clearSavedPosition(trackId) }
        }
    }

    internal companion object {
        private const val TAG = "PlaybackTelemetry"

        /** A skip shorter than this leaves no row. */
        const val MIN_HISTORY_PLAY_MS = 5_000L

        private val IGNORES_RESUME_POINT = setOf(
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK,
            Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
        )

        private const val POSITION_MEMORY_OFF = -1
        private const val POSITION_MEMORY_ALL = 0
        private const val MILLIS_PER_MINUTE = 60_000L
        private const val END_OF_TRACK_MS = 5_000L

        /**
         * A track stopping at its own end must not remember that spot, or restoring it would end it again.
         */
        fun isAtEndOfTrack(positionMs: Long, durationMs: Long): Boolean =
            durationMs > 0 && durationMs - positionMs < END_OF_TRACK_MS

        /** The "remember position" setting: off, every track, or only tracks longer than N minutes. */
        fun remembersPosition(rememberMinutes: Int, durationMs: Long): Boolean = when (rememberMinutes) {
            POSITION_MEMORY_OFF -> false
            POSITION_MEMORY_ALL -> true
            else -> durationMs > rememberMinutes * MILLIS_PER_MINUTE
        }

        fun recordsHistory(privacy: PrivacyPreferences): Boolean = !privacy.privateMode && privacy.saveHistory

        fun recordsStatistics(privacy: PrivacyPreferences): Boolean = !privacy.privateMode && privacy.saveStatistics
    }
}
