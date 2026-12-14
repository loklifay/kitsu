package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.creditedArtists
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.MediaItemMapper.toTrack
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.session.QueueItems
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * When the queue runs out, a shuffled queue reshuffles and plays on.
 * Otherwise "autoplay similar" continues with tracks of the same genre, or else of the same artist.
 */
@UnstableApi
@ServiceScoped
class QueueContinuation @Inject constructor(
    private val trackDao: TrackDao,
    private val items: QueueItems,
    private val castCoordinator: CastCoordinator,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var playbackPrefs = PlaybackPreferences()
    private var similarJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState != Player.STATE_ENDED) {
                cancelSimilar()
                return
            }
            if (!reshuffle()) appendSimilar()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = cancelSimilar()

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) cancelSimilar()
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)

        scope.launch {
            userPreferencesRepository.playbackPreferences.collect {
                playbackPrefs = it
                if (!it.autoPlaySimilar) cancelSimilar()
            }
        }
    }

    override fun detach() {
        cancelSimilar()
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
    }

    /** True once endless shuffle has taken the end of the queue over. */
    private fun reshuffle(): Boolean {
        // Reshuffling needs the local player's shuffle order, which a Cast device does not use.
        if (castCoordinator.isCasting) return false
        val host = host ?: return false
        if (!host.endlessPlayer.reshuffleAndAdvance()) return false
        host.sessionPlayer.play()
        return true
    }

    private fun appendSimilar() {
        val player = host?.sessionPlayer?.takeIf { playbackPrefs.autoPlaySimilar } ?: return
        // Playback order: while shuffling, the last item played is rarely the last in the timeline.
        if (player.mediaItemCount == 0 || player.hasNextMediaItem()) return

        val currentItem = player.currentMediaItem ?: return
        val current = currentItem.toTrack()
        val genre = current.genre?.takeIf { it.isNotBlank() }
        val artist = current.artist.takeIf { it.isNotBlank() }
        val currentId = currentItem.libraryTrackId() ?: 0L

        similarJob?.cancel()
        similarJob = scope.launch {
            val mediaItems = withContext(ioDispatcher) {
                val pool = when {
                    genre != null -> trackDao.getTracksByGenre(genre, SIMILAR_POOL_SIZE)
                    artist != null -> trackDao.getTracksCreditingAny(creditedArtists(artist), SIMILAR_POOL_SIZE)
                    else -> emptyList()
                }
                pool.filter { it.id != currentId }.shuffled().take(SIMILAR_QUEUE_SIZE).map(items::of)
            }
            val target = host?.sessionPlayer ?: return@launch
            if (mediaItems.isEmpty() || !target.stillEndedOn(currentItem)) return@launch
            val firstSimilar = target.mediaItemCount
            target.addMediaItems(mediaItems)
            // An ended player stays ended when items are added. Without play(), a pause at the end holds.
            target.seekTo(firstSimilar, C.TIME_UNSET)
        }
    }

    private fun Player.stillEndedOn(item: MediaItem): Boolean = playbackPrefs.autoPlaySimilar &&
        playbackState == Player.STATE_ENDED &&
        currentMediaItem == item &&
        !hasNextMediaItem()

    private fun cancelSimilar() {
        similarJob?.cancel()
        similarJob = null
    }

    private companion object {
        const val SIMILAR_POOL_SIZE = 20
        const val SIMILAR_QUEUE_SIZE = 10
    }
}
