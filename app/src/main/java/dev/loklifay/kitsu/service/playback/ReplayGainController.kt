package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import dev.loklifay.kitsu.domain.service.ActiveOutputPolicy
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.service.MediaItemMapper.albumId
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tells the sink processors how to apply ReplayGain under the active output's mode. Pure mode applies
 * nothing; in battery mode no processor sees the stream, so the gain goes to the player volume (cut only).
 */
@UnstableApi
@ServiceScoped
class ReplayGainController @Inject constructor(
    private val state: ReplayGainState,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val outputPolicy: ActiveOutputPolicy,
    private val volume: PlaybackVolume,
    private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PlaybackComponent {

    private var player: ExoPlayer? = null
    private var settingsJob: Job? = null
    private var revisionJob: Job? = null
    private var volumeJob: Job? = null
    private val window = Timeline.Window()

    /** What this output asks for, whoever ends up applying it. */
    private var effective = ReplayGainSettings()
    private var outputMode = OutputMode.PROCESSING

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                refresh()
            }
        }
    }

    override fun attach(host: PlaybackHost) {
        player = host.exoPlayer
        host.exoPlayer.addListener(listener)
        settingsJob = scope.launch {
            combine(
                userPreferencesRepository.playbackPreferences.map { it.replayGain }.distinctUntilChanged(),
                outputPolicy.policy,
            ) { settings, policy -> policy.replayGain(settings) to policy.mode }
                .distinctUntilChanged()
                .collect { (settings, mode) ->
                    effective = settings
                    outputMode = mode
                    state.settings = if (mode.processes) settings else settings.copy(mode = ReplayGainMode.OFF)
                    refresh()
                }
        }
        // The processors follow the revision themselves; only the volume path has to ask again.
        revisionJob = scope.launch {
            state.revision.drop(1).collect { if (outputMode == OutputMode.BATTERY) refresh() }
        }
    }

    override fun detach() {
        settingsJob?.cancel()
        revisionJob?.cancel()
        volumeJob?.cancel()
        player?.removeListener(listener)
        player = null
        state.albumContext = emptySet()
        volume.replayGain(1f)
    }

    private fun refresh() {
        val player = player ?: return
        if (effective.mode == ReplayGainMode.OFF) {
            state.albumContext = emptySet()
            applyToVolume(null)
            return
        }
        val timeline = player.currentTimeline
        state.albumContext = if (effective.mode == ReplayGainMode.AUTO && !player.shuffleModeEnabled) {
            albumContext(List(timeline.windowCount) { timeline.getWindow(it, window).albumEntry() })
        } else {
            emptySet()
        }
        val current = player.currentMediaItemIndex
        if (current !in 0 until timeline.windowCount) return applyToVolume(null)
        val item = timeline.getWindow(current, window).mediaItem
        prefetch(item)
        applyToVolume(item, albumContext = window.uid in state.albumContext)
        val next = timeline.getNextWindowIndex(current, player.repeatMode, player.shuffleModeEnabled)
        if (next != C.INDEX_UNSET) prefetch(timeline.getWindow(next, window).mediaItem)
    }

    /** A file outside the library has no stored tags to read here, and takes the untagged level. */
    private fun applyToVolume(item: MediaItem?, albumContext: Boolean = false) {
        volumeJob?.cancel()
        if (outputMode != OutputMode.BATTERY || item == null) {
            volume.replayGain(1f)
            return
        }
        val settings = effective
        val mediaId = item.mediaId
        volumeJob = scope.launch {
            val values = if (item.libraryTrackId() != null) {
                withContext(ioDispatcher) { state.await(state.request(mediaId, null), VOLUME_TAG_WAIT_MS) }
            } else {
                null
            }
            volume.replayGain(settings.factorFor(values, albumContext))
        }
    }

    /** Library tracks only: a file outside it is read by path, which only the processor knows. */
    private fun prefetch(item: MediaItem) {
        if (item.libraryTrackId() != null) state.request(item.mediaId, null)
    }

    private fun Timeline.Window.albumEntry(): Pair<Any, Long?> = uid to mediaItem.albumId()

    private companion object {
        const val VOLUME_TAG_WAIT_MS = 2_000L
    }
}

/** Keys whose previous or next entry in queue order is from the same album. */
internal fun <T : Any> albumContext(entries: List<Pair<T, Long?>>): Set<T> = buildSet {
    entries.forEachIndexed { index, (key, albumId) ->
        if (albumId == null) return@forEachIndexed
        val previous = entries.getOrNull(index - 1)?.second
        val next = entries.getOrNull(index + 1)?.second
        if (previous == albumId || next == albumId) add(key)
    }
}
