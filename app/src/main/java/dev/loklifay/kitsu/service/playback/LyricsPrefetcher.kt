package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.LyricsPrefetch
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.NetworkService
import dev.loklifay.kitsu.domain.service.NetworkState
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.MediaItemMapper.toTrack
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Caches the lyrics of the playing and next library track ahead of opening, when network and policy allow.
 * A track is done only once its lyrics are found, so a failed fetch retries on the next network change.
 */
@UnstableApi
@ServiceScoped
class LyricsPrefetcher @Inject constructor(
    private val resolver: TrackLyricsResolver,
    private val networkService: NetworkService,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var player: Player? = null
    private var job: Job? = null
    private val candidates = MutableStateFlow<List<Track>>(emptyList())
    private val done = HashSet<Long>()
    private val window = Timeline.Window()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(*NEXT_TRACK_EVENTS)) refresh()
        }
    }

    override fun attach(host: PlaybackHost) {
        player = host.sessionPlayer
        host.sessionPlayer.addListener(listener)
        refresh()
        val policy = userPreferencesRepository.lyricsPreferences.map { it.prefetch }.distinctUntilChanged()
        job = scope.launch {
            combine(candidates, policy, networkService.observeNetworkState(), ::fetchable)
                .distinctUntilChanged()
                .collectLatest { tracks -> tracks.forEach { if (resolver.prefetch(it)) done += it.id } }
        }
    }

    override fun detach() {
        job?.cancel()
        player?.removeListener(listener)
        player = null
        candidates.value = emptyList()
        done.clear()
    }

    private fun refresh() {
        val player = player ?: return
        val timeline = player.currentTimeline
        val current = player.currentMediaItemIndex
        if (current !in 0 until timeline.windowCount) return
        val next = timeline.getNextWindowIndex(current, player.repeatMode, player.shuffleModeEnabled)
        val tracks = listOf(current, next)
            .filter { it != C.INDEX_UNSET }
            .map { timeline.getWindow(it, window).mediaItem }
            .filter { it.libraryTrackId() != null }
            .map { it.toTrack() }
        // A timeline change that leaves the playing and the next track alone asks nothing new.
        if (tracks.map { it.id } != candidates.value.map { it.id }) candidates.value = tracks
    }

    private fun fetchable(tracks: List<Track>, policy: String, network: NetworkState): List<Track> {
        val allowed = network.isConnected &&
            when (policy) {
                LyricsPrefetch.ALWAYS -> true
                LyricsPrefetch.WIFI -> network.isUnmetered
                else -> false
            }
        return if (allowed) tracks.filter { it.id !in done } else emptyList()
    }

    private companion object {
        /** What can change the playing or the next track: shuffle and repeat pick the next one too. */
        val NEXT_TRACK_EVENTS = intArrayOf(
            Player.EVENT_TIMELINE_CHANGED,
            Player.EVENT_MEDIA_ITEM_TRANSITION,
            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
            Player.EVENT_REPEAT_MODE_CHANGED,
        )
    }
}
