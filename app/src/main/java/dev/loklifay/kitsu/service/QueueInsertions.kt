package dev.loklifay.kitsu.service

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionCommand
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.inIdOrder
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import dev.loklifay.kitsu.util.Constants
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Play next" and "Add to queue". Commands go out in tap order, after the play issued before them.
 * `onSent` gets whether the command reached the session.
 */
class QueueInsertions(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val externalMedia: ExternalMediaResolver,
    private val events: MutableSharedFlow<PlaybackEvent>,
    private val controller: () -> MediaBrowser?,
    private val deferUntilConnected: (PendingAction) -> Unit,
    private val unknownArtist: () -> String,
    private val tracksById: suspend (List<Long>) -> List<Track>,
    private val sourceList: SourceListPlayback,
    private val replacement: () -> Job?,
) {
    private val inFlight = mutableSetOf<Job>()

    /** The last insertion; the next one waits for it. */
    private var latest: Job? = null

    /**
     * After the current track in playback order, in one command: only the service can place items in the shuffle
     * order. A list past [SourceListHead.DIRECT_LIMIT] goes in as a source list remembering [source].
     */
    fun playNext(
        tracks: List<Track>,
        source: PlaybackSource = PlaybackSource.Library,
        onSent: (Boolean) -> Unit = {},
    ) = send(onSent) { ctrl -> insert(ctrl, tracks, next = true, source) }

    fun addToQueue(
        tracks: List<Track>,
        source: PlaybackSource = PlaybackSource.Library,
        onSent: (Boolean) -> Unit = {},
    ) = send(onSent) { ctrl -> insert(ctrl, tracks, next = false, source) }

    /** Adds what [load] reads. Cancelling the insertion cancels the read. */
    fun queueLoaded(
        next: Boolean,
        source: PlaybackSource,
        onQueued: (count: Int) -> Unit = {},
        load: suspend () -> List<Track>,
    ) {
        var count = 0
        send({ sent -> if (sent) onQueued(count) }) { ctrl ->
            val tracks = load()
            count = tracks.size
            tracks.isNotEmpty() && insert(ctrl, tracks, next, source)
        }
    }

    /** [queueLoaded] for a collection held as ids; a long one is not read as rows. */
    fun queueLoadedIds(
        next: Boolean,
        source: PlaybackSource,
        onQueued: (count: Int) -> Unit = {},
        load: suspend () -> LongArray,
    ) {
        var count = 0
        send({ sent -> if (sent) onQueued(count) }) { ctrl ->
            val ids = load()
            count = ids.size
            ids.isNotEmpty() && insertIds(ctrl, ids, next, source)
        }
    }

    /** Drops every insertion not sent yet, also those waiting for a play to finish; each learns it was not sent. */
    fun cancelPending() {
        inFlight.toList().forEach(Job::cancel)
    }

    private fun send(onSent: (Boolean) -> Unit, command: suspend (MediaBrowser) -> Boolean) {
        val ctrl = controller()
        if (ctrl == null) {
            deferUntilConnected(PendingAction(run = { send(onSent, command) }, drop = { onSent(false) }))
            return
        }
        val earlier = replacement()
        val previous = latest
        val job = scope.launch {
            previous?.join()
            earlier?.join()
            onSent(command(ctrl))
        }
        latest = job
        inFlight += job
        job.invokeOnCompletion { cause ->
            inFlight -= job
            if (cause != null) onSent(false)
        }
    }

    private suspend fun insertIds(ctrl: MediaBrowser, ids: LongArray, next: Boolean, source: PlaybackSource): Boolean {
        if (ids.size > SourceListHead.DIRECT_LIMIT) {
            sourceList.queue(ctrl, ids, next, source)
            return true
        }
        val order = ids.asList()
        val tracks = withContext(ioDispatcher) { tracksById(order.distinct()).inIdOrder(order) }
        return insert(ctrl, tracks, next, source)
    }

    private suspend fun insert(
        ctrl: MediaBrowser,
        tracks: List<Track>,
        next: Boolean,
        source: PlaybackSource,
    ): Boolean {
        if (tracks.size > SourceListHead.DIRECT_LIMIT) {
            sourceList.queue(ctrl, LongArray(tracks.size) { tracks[it].id }, next, source)
            return true
        }
        val items = readableItems(tracks) ?: return false
        if (next) sendPlayNext(ctrl, items) else ctrl.addMediaItems(items)
        return true
    }

    /** The readable tracks as items, the others reported; null when none is readable. */
    private suspend fun readableItems(tracks: List<Track>): List<MediaItem>? {
        val (playable, missing) = withContext(ioDispatcher) { tracks.partition { externalMedia.isAccessible(it) } }
        missing.forEach { events.emit(PlaybackEvent.TrackUnavailable(it, MISSING_FILE_REASON)) }
        if (playable.isEmpty()) return null
        val label = unknownArtist()
        return withContext(ioDispatcher) { playable.map { it.toMediaItem(label) } }
    }

    private suspend fun sendPlayNext(ctrl: MediaBrowser, items: List<MediaItem>) {
        val args = withContext(ioDispatcher) { Bundle().apply { putMediaItems(items) } }
        ctrl.sendCustomCommand(SessionCommand(Constants.CUSTOM_ACTION_PLAY_NEXT, Bundle.EMPTY), args)
    }
}

/** A command issued before the session connected: [run] once it does, [drop] when the connection fails. */
class PendingAction(val run: () -> Unit, val drop: () -> Unit = {})
