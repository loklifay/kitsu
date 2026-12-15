package dev.loklifay.kitsu.service

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionCommand
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.inIdOrder
import dev.loklifay.kitsu.domain.model.indexOfEntry
import dev.loklifay.kitsu.domain.model.isLibraryTrack
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import dev.loklifay.kitsu.service.MediaItemMapper.toRadioMediaItem
import dev.loklifay.kitsu.util.Constants
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Queue half of [PlaybackManager]. [controller] resolves the browser per call because the manager rebuilds it
 * whenever the session dies.
 */
class PlaybackQueueController(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val queues: QueueRepository,
    private val sources: QueueSourceRepository,
    private val externalMedia: ExternalMediaResolver,
    private val events: MutableSharedFlow<PlaybackEvent>,
    private val controller: () -> MediaBrowser?,
    private val deferUntilConnected: (PendingAction) -> Unit,
    /** Drops every command still waiting for the session. */
    private val dropDeferred: () -> Unit,
    private val unknownArtist: () -> String,
    private val isCasting: () -> Boolean,
    /** The library rows of some ids, in no particular order; a gone id is missing. */
    private val tracksById: suspend (List<Long>) -> List<Track>,
) {
    /**
     * The one command that replaces what plays (a list, a station, a switch, an undone clear). The next
     * one cancels it, so a slow read never lands after a newer choice. Adding to the queue runs apart.
     */
    private var replacement: Job? = null

    /** Held for the undo tokens, which have to name their queue without waiting for it. */
    private var activeQueueId = 0L

    /** The sweep that follows a queue change; a new queue cancels the one still running. */
    private var missingScanJob: Job? = null

    private val _unavailableTrackIds = MutableStateFlow<Set<Long>>(emptySet())

    /** Queue entries whose file is gone. They stay in the queue; the player steps over them. */
    val unavailableTrackIds: StateFlow<Set<Long>> = _unavailableTrackIds.asStateFlow()

    private val _playbackSource = MutableStateFlow(PlaybackSource.Library)

    /** The list the current queue was started from, behind "show this track where it came from". */
    val playbackSource: StateFlow<PlaybackSource> = _playbackSource.asStateFlow()

    /** Long lists, kept as the queue's source list; see [playIds]. */
    val sourceList = SourceListPlayback(ioDispatcher, queues, sources, externalMedia, tracksById, unknownArtist)

    val insertions = QueueInsertions(
        scope = scope,
        ioDispatcher = ioDispatcher,
        externalMedia = externalMedia,
        events = events,
        controller = controller,
        deferUntilConnected = deferUntilConnected,
        unknownArtist = unknownArtist,
        tracksById = tracksById,
        sourceList = sourceList,
        replacement = { replacement },
    )

    val removals = QueueRemovals(
        scope = scope,
        queues = queues,
        sources = sources,
        controller = controller,
        activeQueueId = { activeQueueId },
        playbackOrder = ::getQueueEntries,
        deferUntilConnected = deferUntilConnected,
        replace = ::replace,
        cancelReplacement = ::cancelReplacement,
        cancelInsertions = insertions::cancelPending,
        dropDeferred = dropDeferred,
    )

    init {
        // Stored per queue, since it names the list the queue was filled from.
        queues.observeActiveQueueId()
            .onEach {
                activeQueueId = it
                _playbackSource.value = PlaybackSource.decode(queues.sourceOf(it))
            }
            .launchIn(scope)
    }

    private fun replace(block: suspend () -> Unit) {
        cancelReplacement()
        replacement = scope.launch { block() }
    }

    private fun cancelReplacement() {
        replacement?.cancel()
        missingScanJob?.cancel()
    }

    /** [replace] with the browser; before the session is up the command waits for it, in tap order. */
    private fun replaceConnected(block: suspend (MediaBrowser) -> Unit) {
        val ctrl = controller()
        if (ctrl == null) {
            deferUntilConnected(PendingAction(run = { replaceConnected(block) }))
            return
        }
        replace { block(ctrl) }
    }

    /**
     * Plays URIs from "open with" or SEND straight to the player, since their ids are made up; the tapped one first.
     */
    fun playUris(uris: List<Uri>, startIndex: Int = 0) {
        if (uris.isEmpty()) return
        uris.forEach(externalMedia::takeReadPermission)
        val start = startIndex.coerceIn(0, uris.lastIndex)
        val parse = { index: Int -> externalMedia.parseUri(uris[index]) }
        replaceConnected { ctrl ->
            val first = withContext(ioDispatcher) { parse(start).takeIf(externalMedia::isAccessible) }
            if (first == null || uris.size == 1 || isCasting()) {
                val tracks = withContext(ioDispatcher) {
                    uris.indices.map { index -> if (index == start && first != null) first else parse(index) }
                }
                startTracks(ctrl, tracks, start, PlaybackSource.Library)
                return@replaceConnected
            }
            _playbackSource.value = PlaybackSource.Library
            val label = unknownArtist()
            startAlone(ctrl, first, label)
            val tracks = withContext(ioDispatcher) { uris.indices.map { if (it == start) first else parse(it) } }
            fillAround(ctrl, tracks, start, label)
            reportMissingFiles(tracks)
        }
    }

    /**
     * Starts the tapped track alone, then fills the rest around it ([fillAround]), so thousands of
     * entries over IPC and a stat per file do not delay the first note.
     */
    fun playTracks(tracks: List<Track>, startIndex: Int = 0, source: PlaybackSource = PlaybackSource.Library) {
        if (tracks.isEmpty()) return
        playLoaded(source, startIndex) { tracks }
    }

    /** Plays what [load] reads. The read is part of the replacement, so a newer play cancels it too. */
    fun playLoaded(source: PlaybackSource, startIndex: Int = 0, load: suspend () -> List<Track>) {
        replaceConnected { ctrl ->
            val tracks = load()
            if (tracks.isEmpty()) return@replaceConnected
            if (tracks.size > SourceListHead.DIRECT_LIMIT) {
                val start = startIndex.coerceIn(0, tracks.lastIndex)
                startIds(ctrl, LongArray(tracks.size) { tracks[it].id }, start, source, tracks[start])
            } else {
                startTracks(ctrl, tracks, startIndex, source)
            }
        }
    }

    /** [playLoaded] for a collection held as ids; [shuffle] turns the player's shuffle on and starts anywhere. */
    fun playLoadedIds(source: PlaybackSource, shuffle: Boolean = false, load: suspend () -> LongArray) {
        replaceConnected { ctrl ->
            val ids = load()
            if (ids.isEmpty()) return@replaceConnected
            if (shuffle) ctrl.shuffleModeEnabled = true
            startIds(ctrl, ids, if (shuffle) Random.nextInt(ids.size) else 0, source, startTrack = null)
        }
    }

    private suspend fun startTracks(ctrl: MediaBrowser, tracks: List<Track>, startIndex: Int, source: PlaybackSource) {
        val label = unknownArtist()
        val start = withContext(ioDispatcher) {
            firstReadableIndex(tracks, startIndex.coerceIn(0, tracks.lastIndex))
        }
        // Opened files play over the stored queue, which keeps its source and lists.
        val replacesStoredQueue = start != null && tracks.any { it.isLibraryTrack }
        if (replacesStoredQueue) {
            setPlaybackSource(source)
        } else if (start != null) {
            _playbackSource.value = source
        }
        if (start != null && isCasting()) {
            // A Cast receiver ignores items added before it has reported on the load, so the
            // fill below would leave it a one-track queue that ends the session when it runs out.
            val items = withContext(ioDispatcher) { tracks.map { it.toMediaItem(label) } }
            ctrl.setMediaItems(items, start, 0L)
            ctrl.prepare()
            ctrl.play()
        } else if (start != null) {
            startAlone(ctrl, tracks[start], label)
            fillAround(ctrl, tracks, start, label)
        }
        // A queue held whole in the player has no source lists.
        if (replacesStoredQueue) sources.clearSourceLists(queues.activeQueueId())
        reportMissingFiles(tracks)
    }

    private fun startAlone(ctrl: MediaBrowser, track: Track, label: String) {
        ctrl.setMediaItems(listOf(track.toMediaItem(label)), 0, 0L)
        ctrl.prepare()
        ctrl.play()
    }

    /**
     * Plays a list held as ids: short via [playTracks], long as a [SourceListPlayback] so rows are never all loaded.
     */
    fun playIds(
        ids: LongArray,
        startIndex: Int = 0,
        source: PlaybackSource = PlaybackSource.Library,
        startTrack: Track? = null,
    ) {
        if (ids.isEmpty()) return
        replaceConnected { ctrl -> startIds(ctrl, ids, startIndex, source, startTrack) }
    }

    private suspend fun startIds(
        ctrl: MediaBrowser,
        ids: LongArray,
        startIndex: Int,
        source: PlaybackSource,
        startTrack: Track?,
    ) {
        val start = startIndex.coerceIn(0, ids.lastIndex)
        if (ids.size > SourceListHead.DIRECT_LIMIT) {
            if (sourceList.play(ctrl, ids, start, startTrack, source)) setPlaybackSource(source)
            return
        }
        val order = ids.asList()
        val tracks = withContext(ioDispatcher) { tracksById(order.distinct()).inIdOrder(order) }
        if (tracks.isEmpty()) return
        // By entry, not by id: the second of two entries of one track starts at the second.
        startTracks(ctrl, tracks, tracks.indexOfEntry(order, start), source)
    }

    /** The requested track if its file is readable, else the first one in the list that is. */
    private fun firstReadableIndex(tracks: List<Track>, preferred: Int): Int? =
        if (externalMedia.isAccessible(tracks[preferred])) {
            preferred
        } else {
            tracks.indices.firstOrNull { externalMedia.isAccessible(tracks[it]) }
        }

    private suspend fun fillAround(ctrl: MediaBrowser, tracks: List<Track>, start: Int, label: String) {
        if (tracks.size == 1) return
        val (before, after) = withContext(ioDispatcher) {
            tracks.subList(0, start).map { it.toMediaItem(label) } to
                tracks.subList(start + 1, tracks.size).map { it.toMediaItem(label) }
        }
        // What follows first: a "next" pressed right after the tap has somewhere to go.
        if (after.isNotEmpty()) ctrl.addMediaItems(after)
        if (before.isNotEmpty()) ctrl.addMediaItems(0, before)
    }

    /**
     * Marks gone files, so the queue shows the loss. Delayed so the stats do not compete with the
     * decoder's first reads.
     */
    private fun reportMissingFiles(tracks: List<Track>) {
        missingScanJob?.cancel()
        missingScanJob = scope.launch {
            delay(MISSING_SCAN_DELAY_MS)
            val missing = withContext(ioDispatcher) {
                tracks.filterNot { externalMedia.isAccessible(it) }
            }
            val scanned = tracks.mapTo(mutableSetOf()) { it.id }
            val gone = missing.mapTo(mutableSetOf()) { it.id }
            _unavailableTrackIds.update { it - scanned + gone }
            missing.forEach { events.emit(PlaybackEvent.TrackUnavailable(it, MISSING_FILE_REASON)) }
        }
    }

    fun markUnavailable(trackId: Long) {
        _unavailableTrackIds.update { it + trackId }
    }

    /**
     * Bypasses [playTracks]: a stream's reachability cannot be checked on disk, so a dead station
     * surfaces as a player error.
     */
    fun playRadioStation(station: RadioStation) {
        val ctrl = controller()
        if (ctrl == null) {
            scope.launch { events.emit(PlaybackEvent.PlayerUnavailable) }
            return
        }
        _playbackSource.value = PlaybackSource.Library
        cancelReplacement()
        ctrl.setMediaItems(listOf(station.toRadioMediaItem()), 0, 0L)
        ctrl.prepare()
        ctrl.play()
    }

    fun playTrack(track: Track, source: PlaybackSource = PlaybackSource.Library) {
        playTracks(listOf(track), 0, source)
    }

    /** Written even when unchanged: an opened file or a station shows a source it does not store. */
    private fun setPlaybackSource(source: PlaybackSource) {
        _playbackSource.value = source
        scope.launch {
            queues.saveSource(queues.activeQueueId(), source.encode())
        }
    }

    /**
     * Moves an entry in *display* order. With shuffle on the timeline stays and the shuffle order is
     * rewritten, which only the service can do: [MediaBrowser] has no `setShuffleOrder`.
     */
    fun moveInQueue(fromIndex: Int, toIndex: Int) {
        val ctrl = controller() ?: return
        if (fromIndex == toIndex) return

        if (!ctrl.shuffleModeEnabled) {
            if (fromIndex in 0 until ctrl.mediaItemCount && toIndex in 0 until ctrl.mediaItemCount) {
                ctrl.moveMediaItem(fromIndex, toIndex)
            }
            return
        }

        val order = getQueueEntries().map { it.timelineIndex }.toMutableList()
        if (fromIndex !in order.indices || toIndex !in order.indices) return
        order.add(toIndex, order.removeAt(fromIndex))
        ctrl.sendShuffleOrder(order.toIntArray())
    }

    /**
     * Switches to another stored queue. The service does the work: it owns the stored queues and
     * saves the leaving one first.
     */
    fun switchQueue(queueId: Long) {
        val ctrl = controller()
        if (ctrl == null) {
            // Switching before the session is up would create the queue and leave it unplayed.
            deferUntilConnected(PendingAction(run = { switchQueue(queueId) }))
            return
        }
        // What the leaving queue was still loading or about to insert must not land in the next one.
        cancelReplacement()
        insertions.cancelPending()
        ctrl.sendCustomCommand(
            SessionCommand(Constants.CUSTOM_ACTION_SWITCH_QUEUE, Bundle.EMPTY),
            Bundle().apply { putLong(Constants.EXTRA_QUEUE_ID, queueId) },
        )
    }

    /** False only when the queue moved and [trackId] is no longer at [index]; nothing changes then. */
    fun skipToQueueItem(index: Int, trackId: Long? = null): Boolean {
        val ctrl = controller() ?: return true
        val stands = trackId == null ||
            (index < ctrl.mediaItemCount && ctrl.getMediaItemAt(index).mediaId == trackId.toString())
        if (stands) ctrl.seekToDefaultPosition(index)
        return stands
    }

    fun getQueue(): List<MediaItem> = getQueueEntries().map { it.mediaItem }

    /**
     * Queue in playback order. Media3 keeps the timeline in insertion order and walks it through a
     * separate shuffle order, so with shuffle on the raw item list is not the order that plays.
     */
    fun getQueueEntries(): List<QueueEntry> {
        val ctrl = controller() ?: return emptyList()
        val count = ctrl.mediaItemCount
        if (count == 0) return emptyList()

        val timeline = ctrl.currentTimeline
        val current = ctrl.currentMediaItemIndex
        if (!ctrl.shuffleModeEnabled || timeline.isEmpty || current !in 0 until count) {
            return (0 until count).map { QueueEntry(ctrl.getMediaItemAt(it), it) }
        }

        // REPEAT_MODE_OFF keeps the walk finite; with ALL it would cycle forever.
        val order = ArrayDeque<Int>()
        order.addLast(current)

        var index = timeline.getPreviousWindowIndex(current, Player.REPEAT_MODE_OFF, true)
        while (index != C.INDEX_UNSET && order.size < count) {
            order.addFirst(index)
            index = timeline.getPreviousWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        }
        index = timeline.getNextWindowIndex(current, Player.REPEAT_MODE_OFF, true)
        while (index != C.INDEX_UNSET && order.size < count) {
            order.addLast(index)
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        }

        return order.map { QueueEntry(ctrl.getMediaItemAt(it), it) }
    }

    /**
     * The next [count] tracks in playback order, with the timeline index [skipToQueueItem] takes.
     * Steps through the timeline without building the whole queue.
     */
    fun upcomingEntries(count: Int): List<UpcomingEntry> {
        val ctrl = controller() ?: return emptyList()
        if (ctrl.mediaItemCount == 0) return emptyList()
        val timeline = ctrl.currentTimeline
        val entries = mutableListOf<UpcomingEntry>()
        var index = ctrl.currentMediaItemIndex
        repeat(count) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, ctrl.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) return entries
            ctrl.getMediaItemAt(index).mediaId.toLongOrNull()?.let { entries += UpcomingEntry(it, index) }
        }
        return entries
    }

    private companion object {
        /** Long enough for the track that was just tapped to be decoding before the sweep starts. */
        const val MISSING_SCAN_DELAY_MS = 1_500L
    }
}

/**
 * A queue row: the item plus the timeline index Media3 addresses it by. The index differs from the
 * display position when shuffle is on.
 */
data class QueueEntry(val mediaItem: MediaItem, val timelineIndex: Int)

data class UpcomingEntry(val trackId: Long, val timelineIndex: Int)

internal const val MISSING_FILE_REASON = "file_missing"
