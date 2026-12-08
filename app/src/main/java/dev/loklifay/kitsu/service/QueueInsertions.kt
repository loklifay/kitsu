package dev.loklifay.kitsu.service

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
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
 * "Play next" and "Add to queue". Each command is sent after the play issued before it, so it never lands inside
 * that play's fill; before the session is up it waits in tap order. `onSent` learns whether it reached the session.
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

    /**
     * After the current track in playback order, in one command: only the service can place items in the shuffle
     * order. A list past [SourceListPlayback.DIRECT_LIMIT] goes in as a source list remembering [source].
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

    /** A collection held as ids, possibly the whole library: a long one is never read as rows. */
    fun queueIds(ids: LongArray, next: Boolean, source: PlaybackSource, onSent: (Boolean) -> Unit = {}) {
        if (ids.isEmpty()) return
        send(onSent) { ctrl ->
            if (ids.size > SourceListPlayback.DIRECT_LIMIT) {
                sourceList.queue(ctrl, ids, next, source)
                return@send true
            }
            val order = ids.asList()
            val tracks = withContext(ioDispatcher) { tracksById(order.distinct()).inIdOrder(order) }
            insert(ctrl, tracks, next, source)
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
        val job = scope.launch {
            earlier?.join()
            onSent(command(ctrl))
        }
        inFlight += job
        job.invokeOnCompletion { cause ->
            inFlight -= job
            if (cause != null) onSent(false)
        }
    }

    private suspend fun insert(
        ctrl: MediaBrowser,
        tracks: List<Track>,
        next: Boolean,
        source: PlaybackSource,
    ): Boolean {
        if (tracks.size > SourceListPlayback.DIRECT_LIMIT) {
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

    @OptIn(UnstableApi::class)
    private suspend fun sendPlayNext(ctrl: MediaBrowser, items: List<MediaItem>) {
        val bundles = withContext(ioDispatcher) {
            items.mapTo(ArrayList()) { it.toBundleIncludeLocalConfiguration(MediaLibraryInfo.INTERFACE_VERSION) }
        }
        ctrl.sendCustomCommand(
            SessionCommand(Constants.CUSTOM_ACTION_PLAY_NEXT, Bundle.EMPTY),
            Bundle().apply { putParcelableArrayList(Constants.EXTRA_MEDIA_ITEMS, bundles) },
        )
    }
}

/** A command issued before the session connected: [run] once it does, [drop] when the connection fails. */
class PendingAction(val run: () -> Unit, val drop: () -> Unit = {})
