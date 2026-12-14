package dev.loklifay.kitsu.service.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.fromSource
import dev.loklifay.kitsu.service.toQueueRow
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Persists the active queue and restores it into an empty player on attach. Only library tracks are stored, and a
 * queue of nothing else is not written, or opening one shared file would wipe the queue it interrupted.
 */
@UnstableApi
@ServiceScoped
class QueuePersistence @Inject constructor(
    private val queues: QueueRepository,
    private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val writeScope: CoroutineScope,
    private val castCoordinator: CastCoordinator,
) : PlaybackComponent {

    private var host: PlaybackHost? = null

    /** Set once the restore has run, so the empty timeline it starts from is not written back. */
    private var ready = false

    /** Cached: re-reading it costs two lookups on every track change. */
    private var activeQueueId = 0L

    /** Periodic position write; a killed process gives no callback. */
    private var positionTicker: Job? = null

    /** The pending queue write; a burst of timeline changes collapses into the last one. */
    private var saveTracksJob: Job? = null

    /** The queue and contents last written; a timeline change that moved no track rewrites nothing. */
    private var writtenTracks: Pair<Long, List<QueueRow>>? = null

    private var activeQueueJob: Job? = null

    private val switching = Mutex()

    /**
     * Counts the requests that replaced or emptied the player's queue. A switch still reading its queue
     * when one lands drops its load: the later choice wins, from whichever controller it came.
     */
    var replacements = 0L
        private set

    /** True while a switch sets its own items, which are not a replacement of it. */
    private var loading = false

    private val playerListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            // A clear comes through the player itself, with no session callback to announce it.
            if (timeline.isEmpty && !loading) replacements++
            saveTracks()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = saveState()

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            saveState()
            retimePositionTicker(isPlaying)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) saveState()
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)
        scope.launch { switching.withLock { restore() } }
        activeQueueJob = scope.launch { queues.observeActiveQueueId().collect { leaveGoneQueue() } }
    }

    override fun detach() {
        flushTracks()
        saveState()
        positionTicker?.cancel()
        positionTicker = null
        activeQueueJob?.cancel()
        activeQueueJob = null
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
        ready = false
        activeQueueId = 0L
        writtenTracks = null
    }

    /** Only while something plays: paused, the position stands where the pause already wrote it. */
    private fun retimePositionTicker(isPlaying: Boolean) {
        positionTicker?.cancel()
        positionTicker = if (!isPlaying) {
            null
        } else {
            scope.launch {
                while (isActive) {
                    delay(POSITION_SAVE_INTERVAL_MS)
                    saveState()
                }
            }
        }
    }

    /**
     * Loads the active queue paused and unprepared, so a service start does not wake a decoder.
     * The session prepares on the first play request.
     */
    private suspend fun restore() {
        val queueId = queues.activeQueueId()
        activeQueueId = queueId
        if (host?.sessionPlayer?.mediaItemCount == 0) {
            val state = queues.stateOf(queueId)
            val items = storedItems(queueId)
            // Checked again after the read: the user may have started a queue meanwhile.
            val empty = host?.sessionPlayer?.takeIf { it.mediaItemCount == 0 }
            if (empty != null) {
                if (items.isNotEmpty()) {
                    val start = (state?.currentIndex ?: 0).coerceIn(0, items.lastIndex)
                    val window = castCoordinator.windowed(items, start)
                    empty.setMediaItems(window.items, window.startIndex, state?.positionMs ?: 0L)
                }
                ready = true
                return
            }
        }
        if (host == null) return
        ready = true
        // Whoever filled the player (a tap, a resumption) did it while the writes were held back.
        saveTracks()
        saveState()
    }

    /**
     * The stored queue for a play request that found the player empty. Read only: whatever Media3
     * sets from it arrives as an ordinary timeline change, and [restore] then finds the player filled.
     */
    suspend fun storedQueue(wholeQueue: Boolean): MediaSession.MediaItemsWithStartPosition? {
        val queueId = queues.activeQueueId()
        val items = storedItems(queueId)
        if (items.isEmpty()) return null
        val state = queues.stateOf(queueId)
        val index = (state?.currentIndex ?: 0).coerceIn(0, items.lastIndex)
        val positionMs = state?.positionMs ?: 0L
        return if (wholeQueue) {
            MediaSession.MediaItemsWithStartPosition(items, index, positionMs)
        } else {
            MediaSession.MediaItemsWithStartPosition(listOf(items[index]), 0, positionMs)
        }
    }

    /**
     * Saves the current queue (flushing a debounced change) and loads another. Switches run serially.
     */
    fun switchTo(queueId: Long) {
        if (host == null) return
        val generation = replacements
        scope.launch { switching.withLock { switch(queueId, generation) } }
    }

    /** Runs [block] with the id of the queue in the player, with no switch or restore under way. */
    suspend fun betweenSwitches(block: suspend (activeQueueId: Long) -> Unit) = switching.withLock {
        block(activeQueueId)
    }

    /** A switch or an undo requested before this must not load over the new queue. */
    fun queueReplaced() {
        replacements++
    }

    /**
     * A full reset deletes the queue under a live session; only then is the active id followed.
     * During a switch it changes before the player does.
     */
    private suspend fun leaveGoneQueue() = switching.withLock {
        if (!ready || queues.exists(activeQueueId)) return@withLock
        activeQueueId = queues.activeQueueId()
        writtenTracks = null
        saveTracks()
    }

    /** Nothing else is written while it runs: the player is briefly holding one queue and pointing at another. */
    private suspend fun switch(queueId: Long, generation: Long) {
        val player = host?.sessionPlayer ?: return
        val leaving = activeQueueId.takeIf { ready && it != 0L }
        val leavingRows = leaving?.let { storedTrackIds() }
        val leavingPlace = storedPlace()
        val wasPlaying = player.isPlaying
        saveTracksJob?.cancel()
        saveTracksJob = null
        ready = false
        try {
            val previous = leaving ?: queues.activeQueueId()
            if (leavingRows != null) {
                queues.saveRows(previous, leavingRows)
                writtenTracks = previous to leavingRows
            }
            if (previous != queueId) {
                leavingPlace?.let { (index, position) -> queues.saveState(previous, index, position) }
                queues.setActiveQueueId(queueId)
            }
            activeQueueId = queueId
            val state = queues.stateOf(queueId)
            val items = storedItems(queueId)
            if (replacements == generation) load(items, state?.currentIndex ?: 0, state?.positionMs ?: 0L, wasPlaying)
        } finally {
            ready = true
        }
        // What replaced the queue meanwhile was not written while the switch held the writes back.
        if (replacements != generation) {
            saveTracks()
            saveState()
        }
    }

    private fun load(items: List<MediaItem>, index: Int, positionMs: Long, play: Boolean) {
        val player = host?.sessionPlayer ?: return
        loading = true
        try {
            if (items.isEmpty()) {
                player.clearMediaItems()
                return
            }
            val window = castCoordinator.windowed(items, index.coerceIn(0, items.lastIndex))
            player.setMediaItems(window.items, window.startIndex, positionMs)
            if (play) {
                player.prepare()
                player.play()
            }
        } finally {
            loading = false
        }
    }

    /**
     * The stored queue as items, built off the main thread. Items from a source list are marked with it
     * again, so the windows keep growing after a restart.
     */
    private suspend fun storedItems(queueId: Long): List<MediaItem> {
        val entries = queues.entriesOf(queueId)
        val label = context.getString(R.string.unknown_artist)
        return withContext(ioDispatcher) {
            entries.map { entry ->
                val item = entry.track.toMediaItem(label)
                val position = entry.sourcePosition
                val generation = entry.sourceGeneration
                if (generation != null && position != null) item.fromSource(position, generation) else item
            }
        }
    }

    /**
     * Debounced: one queue change arrives as several timeline changes, each rewriting every stored row.
     */
    private fun saveTracks() {
        if (!ready) return
        saveTracksJob?.cancel()
        saveTracksJob = scope.launch {
            delay(QUEUE_WRITE_DEBOUNCE_MS)
            writeTracks()
        }
    }

    /** Writes a debounced change at once: the service is going down and the delay would outlive it. */
    private fun flushTracks() {
        if (saveTracksJob?.isActive != true) return
        saveTracksJob?.cancel()
        saveTracksJob = null
        writeTracks()
    }

    /**
     * Every row is rewritten, so a change that left the tracks alone must not reach the database.
     * The place is saved even when only it moved.
     */
    private fun writeTracks() {
        val queueId = activeQueueId
        val rows = storedTrackIds()?.takeIf { queueId to it != writtenTracks }
        if (rows != null) writtenTracks = queueId to rows
        val place = storedPlace()
        writeScope.launch {
            if (rows != null) queues.saveRows(queueId, rows)
            place?.let { (index, position) -> queues.saveState(queueId, index, position) }
        }
    }

    /** The queue as ids, or null when it is not the kind of queue that gets written down. */
    private fun storedTrackIds(): List<QueueRow>? {
        val player = host?.sessionPlayer ?: return null
        val rows = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).toQueueRow() }
        return rows.takeUnless { player.mediaItemCount > 0 && it.isEmpty() }
    }

    private fun saveState() {
        // A pending write of the rows saves the place too.
        if (!ready || saveTracksJob?.isActive == true) return
        val (index, position) = storedPlace() ?: return
        val queueId = activeQueueId
        writeScope.launch { queues.saveState(queueId, index, position) }
    }

    /**
     * Index and position to write, or null while a stream or an external file plays (that is not the
     * stored queue). The index counts only the stored rows, which leave out what [storedTrackIds] skips.
     */
    private fun storedPlace(): Pair<Int, Long>? {
        val player = host?.sessionPlayer ?: return null
        if (player.currentMediaItem?.libraryTrackId() == null) return null
        val current = player.currentMediaItemIndex
        val unstoredBefore = (0 until current).count { player.getMediaItemAt(it).libraryTrackId() == null }
        return current - unstoredBefore to player.currentPosition
    }

    private companion object {
        /** How much of a track a process kill may cost: one row update, so it can be frequent. */
        const val POSITION_SAVE_INTERVAL_MS = 15_000L

        /** Long enough to swallow the burst a single queue change arrives in. */
        const val QUEUE_WRITE_DEBOUNCE_MS = 400L
    }
}
