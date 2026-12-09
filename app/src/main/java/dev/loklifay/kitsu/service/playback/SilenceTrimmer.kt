package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Skips edge silence. The end is the item's clipping, so the transition stays ordinary; the start is a seek,
 * because clipping it would move position zero, which lyrics, bookmarks and A-B points are measured from.
 */
@UnstableApi
@ServiceScoped
class SilenceTrimmer @Inject constructor(
    private val boundaries: SilenceBoundaries,
    private val crossfadeService: CrossfadeService,
    private val castCoordinator: CastCoordinator,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null

    private var currentTrackJob: Job? = null
    private var lookAheadJob: Job? = null
    private var reconcileJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            trimCurrentTrack()
            lookAhead()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            reconcile()
            lookAhead()
        }

        // Which track comes next decides whether the smart crossfade fades into it.
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            lookAhead()
            reconcile()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            lookAhead()
            reconcile()
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)

        scope.launch {
            // Switching the feature on or moving the threshold has to reach the track already playing.
            combine(boundaries.settings, crossfadeService.settings) { _, _ -> }.collect {
                trimCurrentTrack()
                lookAhead()
                reconcile()
            }
        }
    }

    override fun detach() {
        currentTrackJob?.cancel()
        currentTrackJob = null
        lookAheadJob?.cancel()
        lookAheadJob = null
        reconcileJob?.cancel()
        reconcileJob = null
        boundaries.retainAnalyses(emptySet())
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
    }

    private fun trimCurrentTrack() {
        currentTrackJob?.cancel()
        val trackId = host?.sessionPlayer?.currentMediaItem?.libraryTrackId() ?: return
        if (!boundariesNeeded()) return

        currentTrackJob = scope.launch {
            // The head of the file is decoded first, and the track is already playing its silence.
            val trim = boundaries.resolve(trackId) { contentStartMs ->
                scope.launch { seekPastLeadingSilence(trackId, contentStartMs) }
            }
            trim.contentStartMs?.let { seekPastLeadingSilence(trackId, it) }
            applyClipping()
        }
    }

    private fun seekPastLeadingSilence(trackId: Long, contentStartMs: Long) {
        if (!boundaries.settings.value.mode.trimsStart) return
        val player = host?.sessionPlayer ?: return
        // Analysing a file takes seconds; by now the queue may have moved on to another track.
        if (player.currentMediaItem?.libraryTrackId() != trackId) return
        if (player.currentPosition < contentStartMs) player.seekTo(contentStartMs)
    }

    /** The next track is analysed while the current one plays, so its end is clipped before it starts. */
    private fun lookAhead() {
        lookAheadJob?.cancel()
        val player = host?.sessionPlayer ?: return
        val currentTrackId = player.currentMediaItem?.libraryTrackId()
        val nextTrackId = player.nextMediaItemIndex
            .takeIf { it != C.INDEX_UNSET }
            ?.let { player.getMediaItemAt(it).libraryTrackId() }
        boundaries.retainAnalyses(setOfNotNull(currentTrackId, nextTrackId))
        if (nextTrackId == null || !boundariesNeeded()) return

        lookAheadJob = scope.launch {
            boundaries.resolve(nextTrackId)
            applyClipping()
        }
    }

    private fun reconcile() {
        reconcileJob?.cancel()
        reconcileJob = scope.launch {
            val player = host?.sessionPlayer ?: return@launch
            if (boundaries.settings.value.mode.trimsEnd) {
                boundaries.load(
                    (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).libraryTrackId() },
                )
            }
            applyClipping()
        }
    }

    /**
     * Gives every queue item the end its boundaries call for, with one `replaceMediaItems` per range.
     */
    private fun applyClipping() {
        val player = host?.sessionPlayer ?: return
        val trimsEnd = boundaries.settings.value.mode.trimsEnd
        // A Cast device plays no crossfade, so it gets no end cut for one.
        val crossfadeTrims = crossfadeService.settings.value.followsSilence && !castCoordinator.isCasting
        val playingIndex = player.currentMediaItemIndex
        val updates = HashMap<Int, MediaItem>()

        for (index in 0 until player.mediaItemCount) {
            val endsAtSound = trimsEnd || (crossfadeTrims && crossfadeService.fadesOutOf(player, index))
            reclippedItemAt(player, index, endsAtSound, playingIndex)?.let { updates[index] = it }
        }
        if (updates.isEmpty()) return

        rangesAround(updates.keys, playingIndex).forEach { range ->
            player.replaceMediaItems(
                range.first,
                range.last + 1,
                range.map { updates[it] ?: player.getMediaItemAt(it) },
            )
        }
    }

    /** The item at [index] with the end it ought to have, or null when it already has it or must keep it. */
    private fun reclippedItemAt(player: Player, index: Int, endsAtSound: Boolean, playingIndex: Int): MediaItem? {
        val item = player.getMediaItemAt(index)
        val trackId = item.libraryTrackId() ?: return null
        val endMs = if (endsAtSound) boundaries.trimOf(trackId)?.contentEndMs else null
        val updated = item.endingAt(endMs)
        if (updated === item) return null
        return updated.takeIf { index != playingIndex || mayMoveEndOfPlayingTrack(player, endMs) }
    }

    /**
     * A Cast queue replaces an item by removing and re-adding it (restarting the playing track), a
     * running fade is timed against the old end, and an end this close is already read past.
     */
    private fun mayMoveEndOfPlayingTrack(player: Player, endMs: Long?): Boolean = when {
        castCoordinator.isCasting || crossfadeService.isCrossfading -> false
        endMs == null -> true
        else -> endMs - player.currentPosition > PLAYING_END_MARGIN_MS
    }

    private fun boundariesNeeded(): Boolean {
        val crossfade = crossfadeService.settings.value
        val skipsSilence = boundaries.settings.value.mode != SilenceSkipMode.OFF
        return skipsSilence || crossfade.followsSilence || crossfade.measuresJoints
    }

    internal companion object {
        /** How far ahead of the playing position an end has to be before it may be moved there. */
        private const val PLAYING_END_MARGIN_MS = 2_000L

        /**
         * The ranges of items to replace, split around [skippedIndex] when that item stays as it is.
         */
        fun rangesAround(changed: Set<Int>, skippedIndex: Int): List<IntRange> {
            val span = changed.min()..changed.max()
            if (skippedIndex !in span || skippedIndex in changed) return listOf(span)
            return listOf(span.first..skippedIndex - 1, skippedIndex + 1..span.last).filterNot { it.isEmpty() }
        }
    }
}
