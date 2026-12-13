package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.ownsFile
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.DecodeAdmission.Priority
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import dev.loklifay.kitsu.domain.service.trim.TrimMode
import dev.loklifay.kitsu.domain.service.trim.TrimWorker
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.ui.ConsentKind
import dev.loklifay.kitsu.ui.MediaStoreConsent
import dev.loklifay.kitsu.util.DecodeSpan
import dev.loklifay.kitsu.util.audioContentUriOf
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One track of the batch, shown in the sheet so the cut can be seen and heard before it is made. */
class BatchTrimSample(val track: Track, val index: Int, val waveform: FloatArray?)

sealed interface BatchTrimEvent {
    data object Started : BatchTrimEvent

    /** The batch could not be handed to the worker; nothing runs. */
    data object NotStarted : BatchTrimEvent
}

/** Starts the background batch trim; the worker cannot show the consent dialog, so a replace asks first. */
@HiltViewModel
class BatchTrimViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val trackRepository: TrackRepository,
    private val waveformCacheService: WaveformCacheService,
    private val consent: MediaStoreConsent,
    playbackManager: PlaybackManager,
    preferences: UserPreferencesRepository,
) : ViewModel() {

    /** The scan's minimum length: a track cut below it does not stay in the library. */
    val libraryMinMs: StateFlow<Long> = preferences.libraryMinMs(viewModelScope)

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())

    /** The batch in the order it was chosen; the sheet counts the tracks the cut would leave alone. */
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _sample = MutableStateFlow<BatchTrimSample?>(null)
    val sample: StateFlow<BatchTrimSample?> = _sample.asStateFlow()

    private var headMs = 0L
    private var tailMs = 0L

    val preview = TrimPreview(context, viewModelScope, playbackManager::pause) { previewEdit() }

    private var sampleJob: Job? = null

    fun load(trackIds: List<Long>) {
        started = false
        viewModelScope.launch {
            val byId = trackRepository.getByIds(trackIds).associateBy { it.id }
            _tracks.value = trackIds.mapNotNull(byId::get).filter { it.ownsFile }
            showSample(0)
        }
    }

    fun showSample(index: Int) {
        val track = _tracks.value.getOrNull(index) ?: return
        preview.stop()
        _sample.value = BatchTrimSample(track, index, null)
        sampleJob?.cancel()
        sampleJob = viewModelScope.launch {
            val waveform = waveformCacheService.getWaveform(track.filePath, DecodeSpan.WHOLE, Priority.USER)
            _sample.value = BatchTrimSample(track, index, waveform)
        }
    }

    /** The cut as the sheet shows it, which the preview follows while it plays. */
    fun setCut(headMs: Long, tailMs: Long) {
        this.headMs = headMs
        this.tailMs = tailMs
        preview.followEdges()
    }

    /** What the preview plays: the sample with the cut applied, as the editor's single-track state. */
    private fun previewEdit(): TrimEditorState {
        val track = _sample.value?.track ?: return TrimEditorState()
        val end = (track.duration - tailMs).coerceAtLeast(headMs)
        return TrimEditorState(track = track, durationMs = track.duration, startMs = headMs, endMs = end)
    }

    private val _events = MutableSharedFlow<BatchTrimEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<BatchTrimEvent> = _events.asSharedFlow()

    private val submission = SingleSubmission()
    val submitting: StateFlow<Boolean> = submission.busy

    /** Holds until the next [load], as the sheet stays on screen for a moment after the start. */
    private var started = false

    /** A refused consent starts nothing. One opening of the sheet starts at most one batch. */
    fun start(trackIds: List<Long>, headMs: Long, tailMs: Long, mode: TrimMode) {
        if (started) return
        preview.stop()
        submission.launchIn(viewModelScope) {
            val uris = if (mode == TrimMode.REPLACE) urisNeedingConsent(trackIds) else emptyList()
            if (uris.isNotEmpty() && consent.ask(ConsentKind.WRITE, uris).refused) return@launchIn
            started = TrimWorker.enqueue(context, trackIds, headMs, tailMs, mode)
            _events.emit(if (started) BatchTrimEvent.Started else BatchTrimEvent.NotStarted)
        }
    }

    /** Releases the preview player; the next batch starts from scratch. */
    fun close() {
        preview.release()
        sampleJob?.cancel()
        _sample.value = null
        _tracks.value = emptyList()
    }

    override fun onCleared() {
        preview.release()
    }

    private suspend fun urisNeedingConsent(trackIds: List<Long>): List<Uri> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
        val paths = _tracks.value.takeIf { it.isNotEmpty() }?.map { it.filePath }
            ?: trackRepository.getByIds(trackIds).map { it.filePath }
        paths.mapNotNull { path -> path.takeUnless { File(it).canWrite() }?.let { context.audioContentUriOf(it) } }
    }
}

/** How many of [tracks] a cut of [headMs] and [tailMs] would leave as they are, being no longer than it. */
fun tracksTooShort(tracks: List<Track>, headMs: Long, tailMs: Long): Int =
    if (headMs + tailMs <= 0) 0 else tracks.count { it.duration <= headMs + tailMs }

/** How many of [tracks] the cut would leave shorter than [libraryMinMs], without counting those it leaves alone. */
fun tracksShorterThan(libraryMinMs: Long, tracks: List<Track>, headMs: Long, tailMs: Long): Int =
    if (libraryMinMs <= 0 || headMs + tailMs <= 0) {
        0
    } else {
        tracks.count { it.duration > headMs + tailMs && it.duration - headMs - tailMs < libraryMinMs }
    }
