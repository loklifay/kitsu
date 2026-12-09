package dev.loklifay.kitsu.ui.viewmodels

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackParameters
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.repository.SourceListWindow
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.PlaybackSourceType
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.RepeatMode
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.repository.TrackVisibilityRepository
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.domain.service.DecodeAdmission.Priority
import dev.loklifay.kitsu.domain.service.DynamicColorService
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import dev.loklifay.kitsu.domain.service.trim.ReplacedFiles
import dev.loklifay.kitsu.service.MediaItemMapper.trackId
import dev.loklifay.kitsu.service.PlaybackEvent
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.service.QueueEntry
import dev.loklifay.kitsu.service.QueueNeighbours
import dev.loklifay.kitsu.service.QueueRemoval
import dev.loklifay.kitsu.service.QueueSnapshot
import dev.loklifay.kitsu.service.playback.decodeTrackParameters
import dev.loklifay.kitsu.service.playback.encodeTrackParameters
import dev.loklifay.kitsu.util.DecodeSpan
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Resolved against the activity: one instance per entry would repeat colour extraction and waveform decode. */
@Composable
fun sharedPlayerViewModel(): PlayerViewModel {
    val owner = LocalActivity.current as? ViewModelStoreOwner
    return if (owner != null) hiltViewModel(owner) else hiltViewModel()
}

/** The progress bar shapes that draw the file's own waveform; the others never ask for one. */
internal fun drawsWaveform(progressBarStyle: String): Boolean =
    progressBarStyle == "sound" || progressBarStyle == "wave"

/**
 * How much of the file the progress bar spans. Skip-silence ends a track before its file does and the bar
 * measures the playable length, so the waveform stops where the bar does.
 */
internal fun playableFraction(state: PlaybackState): Float {
    val fileDurationMs = state.currentTrack?.duration ?: 0L
    if (fileDurationMs <= 0L || state.durationMs !in 1 until fileDurationMs) return 1f
    return state.durationMs.toFloat() / fileDurationMs
}

/** The leading [fraction] of the waveform, or the same array when all of it plays. */
internal fun FloatArray.playablePart(fraction: Float): FloatArray {
    val bars = (size * fraction).roundToInt().coerceIn(1, size)
    return if (bars == size) this else copyOf(bars)
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playbackManager: PlaybackManager,
    private val trackRepository: TrackRepository,
    private val visibility: TrackVisibilityRepository,
    private val playlistRepository: PlaylistRepository,
    private val dynamicColorService: DynamicColorService,
    private val artistRepository: dev.loklifay.kitsu.domain.repository.ArtistRepository,
    private val waveformCacheService: WaveformCacheService,
    private val visualizerService: dev.loklifay.kitsu.domain.service.VisualizerService,
    private val replacedFiles: ReplacedFiles,
    private val albumRepository: AlbumRepository,
    private val folderRepository: FolderRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    val playbackState: StateFlow<PlaybackState> = playbackManager.playbackState
    val playbackEvents: SharedFlow<PlaybackEvent> = playbackManager.events
    val playbackSource: StateFlow<PlaybackSource> = playbackManager.queue.playbackSource

    /** What of each long list in the queue lies outside the player's window, and where it came from, by generation. */
    val queueSourceWindows: StateFlow<Map<Long, SourceListWindow>> = playbackManager.queue.sourceList.windows
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyMap())

    /** Queue entries whose file is gone; the queue draws them struck through. */
    val unavailableTrackIds: StateFlow<Set<Long>> = playbackManager.queue.unavailableTrackIds

    val queueNeighbours: StateFlow<QueueNeighbours> = playbackManager.queueNeighbours

    /** Ticks ~4×/sec; collect only in a leaf composable. */
    val positionMs: StateFlow<Long> = playbackManager.positionMs

    /** [playbackState] with the position fields held still: emits only on real changes. */
    val uiState: StateFlow<PlaybackState> = playbackManager.uiState

    private val _artworkColors = MutableStateFlow(ArtworkColors.DEFAULT)
    val artworkColors: StateFlow<ArtworkColors> = _artworkColors.asStateFlow()

    private val fileWaveform = MutableStateFlow<FloatArray?>(null)

    /** The current track's waveform, cut where playback ends. */
    val waveformData: StateFlow<FloatArray?> = combine(
        fileWaveform,
        uiState.map(::playableFraction).distinctUntilChanged(),
    ) { waveform, fraction -> waveform?.playablePart(fraction) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The name of the list the queue was started from, for the "playing from" line.
     * Null where the kind alone says it (the library) or the name comes from resources (system lists).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val playbackSourceName: StateFlow<String?> = playbackSource
        .flatMapLatest { source ->
            when (source.type) {
                PlaybackSourceType.FOLDER -> folderRepository.observeNode(source.id).map { it?.folder?.name }

                PlaybackSourceType.ALBUM -> albumRepository.getById(source.id).map { it?.name }

                PlaybackSourceType.ARTIST -> artistRepository.getById(source.id).map { it?.name }

                PlaybackSourceType.PLAYLIST, PlaybackSourceType.SMART_PLAYLIST ->
                    playlistRepository.getById(source.id).map { it?.name }

                PlaybackSourceType.GENRE, PlaybackSourceType.COMPOSER,
                PlaybackSourceType.SEARCH, PlaybackSourceType.LIBRARY_FILTER,
                -> flowOf(source.key)

                PlaybackSourceType.LIBRARY, PlaybackSourceType.SYSTEM_PLAYLIST -> flowOf(null)
            }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    /** Tracks that play at a speed and pitch of their own. */
    val keptParameterTrackIds: StateFlow<Set<Long>> = userPreferencesRepository
        .preferenceFlow(PreferenceKeys.TRACK_PLAYBACK_PARAMS, "")
        .map { decodeTrackParameters(it).keys }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptySet())

    val visualizerFft: StateFlow<FloatArray> = visualizerService.fftData
    val visualizerWaveform: StateFlow<FloatArray> = visualizerService.waveformData
    val visualizerBass: StateFlow<Float> = visualizerService.bassLevel

    /** Analysis runs only while a visualiser is mounted; these bracket that. */
    fun acquireVisualizer() = visualizerService.acquire()

    fun releaseVisualizer() = visualizerService.release()

    private var prefetchJob: Job? = null

    init {
        followReplacedFiles()
        playbackManager.connect()

        // "Dynamic colours from artwork" covers the whole app; with it off no cover is decoded here.
        viewModelScope.launch {
            combine(
                playbackState.distinctUntilChangedBy { it.currentTrack?.artworkUri },
                userPreferencesRepository.themePreferences.map { it.dynamicColorFromArtwork },
            ) { state, fromArtwork -> state.currentTrack?.artworkUri?.takeIf { fromArtwork } }
                .distinctUntilChanged()
                .collect { artworkUri -> _artworkColors.value = dynamicColorService.extractColors(artworkUri) }
        }

        // A waveform costs a full decode, so it is read only for the bar shapes that draw one.
        viewModelScope.launch {
            combine(
                playbackState.distinctUntilChangedBy { it.currentTrack?.id },
                userPreferencesRepository.appearancePreferences.map { drawsWaveform(it.progressBarStyle) },
            ) { state, wanted ->
                state.currentTrack
                    ?.takeIf { wanted && it.filePath.isNotBlank() }
                    ?.let { it.filePath to DecodeSpan.of(it.cue) }
            }
                .distinctUntilChanged()
                // Latest: a skip cancels the decode still running for the previous track.
                .collectLatest { played ->
                    fileWaveform.value = null
                    if (played == null) {
                        prefetchJob?.cancel()
                        return@collectLatest
                    }
                    fileWaveform.value = waveformCacheService.playingWaveform(played.first, played.second)
                    prefetchNeighbourWaveforms()
                }
        }
    }

    /**
     * A trim that rewrote the playing file keeps its id and path, so the collector above does not see it.
     * The trimmer has already cached the new waveform, so this read needs no decode.
     */
    private fun followReplacedFiles() {
        viewModelScope.launch {
            replacedFiles.events.collect { replaced ->
                val track = uiState.value.currentTrack?.takeIf { it.id == replaced.trackId } ?: return@collect
                if (fileWaveform.value != null) {
                    fileWaveform.value = waveformCacheService.playingWaveform(track.filePath, DecodeSpan.of(track.cue))
                }
            }
        }
    }

    /** Warms the waveform cache for the playback-order neighbours. */
    private fun prefetchNeighbourWaveforms() {
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            val neighbours = playbackManager.queueNeighbours.value
            listOfNotNull(neighbours.next, neighbours.previous)
                .filter { it.filePath.isNotEmpty() }
                .forEach { track ->
                    waveformCacheService.getWaveform(track.filePath, DecodeSpan.of(track.cue), Priority.BACKGROUND)
                }
        }
    }

    fun playPause() = playbackManager.playPause()

    fun play() = playbackManager.play()

    fun pause() = playbackManager.pause()

    /** Stops and drops the queue, dismissing the mini-player. */
    fun dismissPlayback() = playbackManager.stopAndClear()

    fun seekTo(positionMs: Long) = playbackManager.seekTo(positionMs)

    fun seekToNext() = playbackManager.seekToNext()

    fun seekToPrevious() = playbackManager.seekToPrevious()

    fun seekToPreviousTrack() = playbackManager.seekToPreviousTrack()

    fun seekBack() = playbackManager.seekBack()

    fun seekForward() = playbackManager.seekForward()

    fun playTrack(track: Track, source: PlaybackSource = PlaybackSource.Library) =
        playbackManager.queue.playTrack(track, source)

    fun playTracks(tracks: List<Track>, startIndex: Int = 0, source: PlaybackSource = PlaybackSource.Library) =
        playbackManager.queue.playTracks(tracks, startIndex, source)

    /** Plays [ids] from [startIndex]: a list read as an order, whose rows were never all loaded. */
    fun playOrder(ids: LongArray, startIndex: Int, source: PlaybackSource = PlaybackSource.Library) =
        playbackManager.queue.playIds(ids, startIndex, source)

    fun addToQueue(track: Track) = playbackManager.queue.insertions.addToQueue(listOf(track))

    /** [onSent] learns whether the command reached the session. */
    fun playNext(track: Track, onSent: (Boolean) -> Unit = {}) =
        playbackManager.queue.insertions.playNext(listOf(track), onSent = onSent)

    fun moveInQueue(from: Int, to: Int) = playbackManager.queue.moveInQueue(from, to)

    /** Not from uiState, whose position is frozen; undo needs the live position. */
    fun clearQueue(): QueueSnapshot? = playbackManager.queue.removals.clearQueue(positionMs.value)

    fun restoreQueue(snapshot: QueueSnapshot) = playbackManager.queue.removals.restoreQueue(snapshot)

    fun skipToQueueItem(index: Int) = playbackManager.queue.skipToQueueItem(index)

    /** Queue in playback order (shuffle-aware), with the timeline index each row maps back to. */
    fun getQueueEntries(): List<QueueEntry> = playbackManager.queue.getQueueEntries()

    fun toggleShuffle() = playbackManager.toggleShuffle()

    fun cycleRepeatMode() = playbackManager.cycleRepeatMode()

    fun toggleFavorite() {
        playbackManager.toggleFavorite()
    }

    fun toggleFavorite(trackId: Long, currentState: Boolean) {
        viewModelScope.launch {
            trackRepository.setFavorite(trackId, !currentState)
        }
    }

    fun hideTrack(trackId: Long) {
        viewModelScope.launch {
            visibility.setHidden(trackId, true)
        }
    }

    fun unhideTrack(trackId: Long) {
        viewModelScope.launch {
            visibility.setHidden(trackId, false)
        }
    }

    /** Appends the whole queue to an existing playlist. Reports how many tracks were added. */
    fun addQueueToPlaylist(playlistId: Long, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val trackIds = playbackManager.queue.sourceList.wholeQueue(
                playbackManager.queue.getQueue(),
                repeatsAll = playbackManager.playbackState.value.repeatMode == RepeatMode.ALL,
            )
            if (trackIds.isNotEmpty()) {
                playlistRepository.addTracksToPlaylist(playlistId, trackIds)
            }
            onDone(trackIds.size)
        }
    }

    /** [onError] also covers a queue with no library track in it: a stream or an opened file has no row. */
    @Suppress("TooGenericExceptionCaught") // a failed write is reported to the user, never fatal
    fun saveQueueAsPlaylist(name: String, onSuccess: () -> Unit, onError: () -> Unit) {
        viewModelScope.launch {
            try {
                val trackIds = playbackManager.queue.sourceList.wholeQueue(
                    playbackManager.queue.getQueue(),
                    repeatsAll = playbackManager.playbackState.value.repeatMode == RepeatMode.ALL,
                )
                if (trackIds.isEmpty()) {
                    onError()
                    return@launch
                }
                val playlistId = playlistRepository.createPlaylist(name)
                playlistRepository.addTracksToPlaylist(playlistId, trackIds)
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Saving the queue as \"$name\" failed", e)
                onError()
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) = playbackManager.setPlaybackSpeed(speed)

    /** With [keepForTrackId] the service applies the pair to that track only; otherwise it is the global setting. */
    fun applyPlaybackParameters(speed: Float, pitch: Float, keepForTrackId: Long?, currentTrackId: Long?) {
        viewModelScope.launch {
            val kept = decodeTrackParameters(
                userPreferencesRepository.readPreference(PreferenceKeys.TRACK_PLAYBACK_PARAMS, ""),
            )
            val updated = when {
                keepForTrackId != null -> kept + (keepForTrackId to PlaybackParameters(speed, pitch))
                currentTrackId != null -> kept - currentTrackId
                else -> kept
            }
            if (updated != kept) {
                userPreferencesRepository.updatePreference(
                    PreferenceKeys.TRACK_PLAYBACK_PARAMS,
                    encodeTrackParameters(updated),
                )
            }
            if (keepForTrackId == null) playbackManager.setPlaybackParameters(speed, pitch)
        }
    }

    /** Takes queue entries out, for "remove played" and "remove unavailable"; null when none went. */
    fun removeQueueEntries(timelineIndices: Collection<Int>): QueueRemoval? =
        playbackManager.queue.removals.removeEntries(timelineIndices)

    fun restoreQueueEntries(removal: QueueRemoval) = playbackManager.queue.removals.restoreEntries(removal)

    suspend fun artistsOf(track: Track): List<Artist> = artistRepository.creditedOn(track.id, track.artist)
}

private const val TAG = "PlayerViewModel"

private const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
