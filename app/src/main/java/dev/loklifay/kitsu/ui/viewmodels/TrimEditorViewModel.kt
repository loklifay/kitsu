package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.DecodeAdmission.Priority
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.HapticService
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import dev.loklifay.kitsu.domain.service.trim.AudioTrimmer
import dev.loklifay.kitsu.domain.service.trim.MovedLyrics
import dev.loklifay.kitsu.domain.service.trim.TrimFailure
import dev.loklifay.kitsu.domain.service.trim.TrimMode
import dev.loklifay.kitsu.domain.service.trim.TrimPeaks
import dev.loklifay.kitsu.domain.service.trim.TrimPlan
import dev.loklifay.kitsu.domain.service.trim.TrimResult
import dev.loklifay.kitsu.domain.service.trim.TrimmedLyrics
import dev.loklifay.kitsu.domain.service.trim.trimDetailBars
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.ui.ConsentKind
import dev.loklifay.kitsu.ui.MediaStoreConsent
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which edge the fine controls move: the kept range's, or one side of a cut-out piece. */
sealed interface TrimHandle {
    data object Start : TrimHandle
    data object End : TrimHandle
    data class CutStart(val index: Int) : TrimHandle
    data class CutEnd(val index: Int) : TrimHandle
}

data class TrimEditorState(
    val track: Track? = null,
    val durationMs: Long = 0,
    val startMs: Long = 0,
    val endMs: Long = 0,
    /** Pieces to remove, in milliseconds; they may overlap or lie outside the kept range. */
    val cuts: List<LongRange> = emptyList(),
    val selected: TrimHandle = TrimHandle.Start,
    val waveform: List<Float>? = null,
    val lossless: Boolean = true,
    val mode: TrimMode = TrimMode.REPLACE,
    val saving: Boolean = false,
    val sharing: Boolean = false,
    val canUndo: Boolean = false,
    /** The file version the editor opened; a save or a share is refused once it differs. */
    val sourceVersion: FileVersion? = null,
) {
    val busy: Boolean get() = saving || sharing

    /** The opened file's version and engine are known; until then [lossless] and [mode] are only defaults. */
    val ready: Boolean get() = sourceVersion != null

    /** Anything moved away from the whole file: what leaving without saving would lose. */
    val edited: Boolean get() = startMs > 0 || endMs < durationMs || cuts.isNotEmpty()

    val plan: TrimPlan get() = TrimPlan.ofMillis(durationMs, startMs, endMs, cuts)

    /** How many files a split would write: the stretches left between the cuts. */
    val pieces: Int get() = plan.spans.size

    val keptMs: Long get() = keptLengthsUs().sum() / TrimPlan.MICROS_PER_MILLI

    /** How many of the files a save writes the library would refuse, being shorter than [libraryMinMs]. */
    fun filesShorterThan(libraryMinMs: Long): Int {
        if (libraryMinMs <= 0 || !edited) return 0
        val minUs = libraryMinMs * TrimPlan.MICROS_PER_MILLI
        val lengths = keptLengthsUs()
        return when {
            mode == TrimMode.SPLIT -> lengths.count { it < minUs }
            lengths.sum() < minUs -> 1
            else -> 0
        }
    }

    private fun keptLengthsUs(): List<Long> {
        val sourceUs = durationMs * TrimPlan.MICROS_PER_MILLI
        return plan.spans.map { it.endUs.coerceAtMost(sourceUs) - it.startUs }
    }
}

sealed interface TrimEditorEvent {
    data class Saved(
        val outputPath: String,
        val mode: TrimMode,
        val files: Int,
        val tagsLost: Boolean,
        val movedLyrics: MovedLyrics?,
    ) : TrimEditorEvent
    data class Failed(val reason: TrimFailure) : TrimEditorEvent
    data class ReadyToShare(val path: String) : TrimEditorEvent
}

/**
 * The single-track trim editor: the range, the cut-out pieces and the save.
 * Audio while editing belongs to [preview], which runs a player of its own and pauses the main one.
 */
@HiltViewModel
class TrimEditorViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val audioTrimmer: AudioTrimmer,
    private val waveformCacheService: WaveformCacheService,
    private val hapticService: HapticService,
    private val trimmedLyrics: TrimmedLyrics,
    private val consent: MediaStoreConsent,
    playbackManager: PlaybackManager,
    preferences: UserPreferencesRepository,
) : ViewModel() {

    /** The scan's minimum length: a result shorter than it does not stay in the library. */
    val libraryMinMs: StateFlow<Long> = preferences.libraryMinMs(viewModelScope)

    /** Runs outside this view model; the screen has closed by the time the toast's undo is pressed. */
    fun undoLyricsMove(moved: MovedLyrics) = trimmedLyrics.undo(moved)

    private val _state = MutableStateFlow(TrimEditorState())
    val state: StateFlow<TrimEditorState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<TrimEditorEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<TrimEditorEvent> = _events.asSharedFlow()

    /**
     * A finer waveform for zooming, decoded once per opened track.
     * Null until ready; [TrimEditorState.waveform] stands in meanwhile.
     */
    private val _detailedPeaks = MutableStateFlow<FloatArray?>(null)
    val detailedPeaks: StateFlow<FloatArray?> = _detailedPeaks.asStateFlow()

    val preview = TrimPreview(context, viewModelScope, playbackManager::pause) { _state.value }

    private var detailJob: Job? = null
    private var supportJob: Job? = null

    private val history = TrimHistory()

    private fun showCoarse(track: Track, waveform: FloatArray) =
        _state.update { if (it.track?.id == track.id) it.copy(waveform = waveform.toList()) else it }

    fun open(track: Track) {
        preview.stop()
        history.clear()
        _state.value = TrimEditorState(track = track, durationMs = track.duration, endMs = track.duration)
        supportJob?.cancel()
        supportJob = viewModelScope.launch {
            val support = audioTrimmer.supportFor(track.filePath)
            val lossless = support.lossless
            _state.update {
                it.copy(
                    lossless = lossless,
                    mode = if (lossless) it.mode else TrimMode.COPY,
                    sourceVersion = support.version,
                )
            }
        }
        _detailedPeaks.value = null
        detailJob?.cancel()
        // One decode for both shapes; a cached coarse one shows at once while the fine one decodes.
        detailJob = viewModelScope.launch {
            waveformCacheService.cachedWaveform(track.filePath)?.let { showCoarse(track, it) }
            val bars = trimDetailBars(track.duration)
            val waveforms = waveformCacheService.getWaveformWithDetail(track.filePath, bars, Priority.USER)
            waveforms.coarse?.let { showCoarse(track, it) }
            _detailedPeaks.value = waveforms.detailed
        }
    }

    /**
     * Snaps a released edge into the adjacent pause, if the music pauses there, with a detent tick
     * since the finger cannot see where it landed. It ends the drag's undo entry.
     */
    fun snapToQuiet(handle: TrimHandle) {
        val before = positionOf(_state.value, handle)
        val quiet = peaks()?.quietNear(before)
        if (quiet != null && quiet != before) {
            move(handle, quiet)
            if (positionOf(_state.value, handle) != before) hapticService.selection()
        }
        history.close()
    }

    /** A dragged edge: the whole drag, up to [snapToQuiet], is one undo. */
    fun drag(handle: TrimHandle, positionMs: Long) {
        recordUndo(group = handle)
        move(handle, positionMs)
    }

    /** A typed time: one undo of its own. */
    fun commit(handle: TrimHandle, positionMs: Long) {
        recordUndo()
        move(handle, positionMs)
    }

    fun undo() {
        val snapshot = history.undo() ?: return
        _state.update {
            it.copy(
                startMs = snapshot.startMs,
                endMs = snapshot.endMs,
                cuts = snapshot.cuts,
                selected = snapshot.selected,
                mode = snapshot.mode,
                canUndo = history.canUndo,
            )
        }
        preview.followEdges()
    }

    private fun recordUndo(group: Any? = null) {
        val state = _state.value
        history.record(TrimSnapshot(state.startMs, state.endMs, state.cuts, state.selected, state.mode), group)
        _state.update { it.copy(canUndo = history.canUndo) }
    }

    private fun peaks(): TrimPeaks? {
        val state = _state.value
        val levels = _detailedPeaks.value ?: state.waveform?.toFloatArray() ?: return null
        return TrimPeaks(levels, state.durationMs)
    }

    fun select(handle: TrimHandle) = _state.update { it.copy(selected = handle) }

    /**
     * Moves [handle] to [positionMs], clamped between its neighbours.
     * A cut edge outside the kept range can move up to its current place.
     */
    private fun move(handle: TrimHandle, positionMs: Long) {
        _state.update { state ->
            val clamped = positionMs.coerceIn(0, state.durationMs)
            when (handle) {
                TrimHandle.Start -> state.copy(startMs = clamped.coerceAtMost(state.endMs - MIN_KEPT_MS))

                TrimHandle.End -> state.copy(endMs = clamped.coerceAtLeast(state.startMs + MIN_KEPT_MS))

                is TrimHandle.CutStart -> state.withCut(handle.index) { cut ->
                    clamped.coerceIn(minOf(state.startMs, cut.first), cut.last - MIN_KEPT_MS)..cut.last
                }

                is TrimHandle.CutEnd -> state.withCut(handle.index) { cut ->
                    cut.first..clamped.coerceIn(cut.first + MIN_KEPT_MS, maxOf(state.endMs, cut.last))
                }
            }.copy(selected = handle)
        }
        preview.followEdges()
    }

    /** Steps on one edge in a row are one undo, until something else is done. */
    fun nudge(handle: TrimHandle, deltaMs: Long) {
        recordUndo(group = NudgeGroup(handle))
        move(handle, positionOf(_state.value, handle) + deltaMs)
    }

    /** Puts [handle] at the preview position, playing or paused; does nothing without one. */
    fun moveToPlayhead(handle: TrimHandle) {
        val position = preview.positionMs.value
        if (position < 0) return
        recordUndo()
        move(handle, position)
    }

    /** A new piece to cut, centred on the preview position if there is one, else on the middle of the kept range. */
    fun addCut() {
        recordUndo()
        _state.update { state -> withNewCut(state) }
    }

    private fun withNewCut(state: TrimEditorState): TrimEditorState {
        val centre = preview.positionMs.value.takeIf { it >= 0 } ?: ((state.startMs + state.endMs) / 2)
        val half = DEFAULT_CUT_MS / 2
        val first = (centre - half).coerceIn(state.startMs, state.endMs)
        val last = (centre + half).coerceIn(first, state.endMs)
        if (last - first < MIN_KEPT_MS) return state
        val cuts = state.cuts + listOf(first..last)
        return state.copy(cuts = cuts, selected = TrimHandle.CutStart(cuts.lastIndex))
    }

    fun removeCut(index: Int) {
        recordUndo()
        _state.update { state -> withoutCut(state, index) }
    }

    private fun withoutCut(state: TrimEditorState, index: Int): TrimEditorState {
        val cuts = state.cuts.filterIndexed { i, _ -> i != index }
        // A split with nothing left to split at is just a copy.
        val mode = if (cuts.isEmpty() && state.mode == TrimMode.SPLIT) TrimMode.COPY else state.mode
        return state.copy(cuts = cuts, selected = TrimHandle.Start, mode = mode)
    }

    fun setMode(mode: TrimMode) = _state.update {
        if (mode == TrimMode.REPLACE && !it.lossless) it else it.copy(mode = mode)
    }

    fun save() {
        val state = _state.value
        val track = state.track ?: return
        if (state.busy || !state.ready) return
        preview.stop()
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val peaks = _detailedPeaks.value ?: state.waveform?.toFloatArray()
            val trim = suspend {
                audioTrimmer.trim(track.id, track.filePath, state.plan, state.mode, peaks, state.sourceVersion)
            }
            val result = when (val first = trim()) {
                is TrimResult.NeedsConsent ->
                    if (consent.ask(ConsentKind.WRITE, listOf(first.uri)).allGranted) trim() else null

                else -> first
            }
            val event = when (result) {
                is TrimResult.Done ->
                    TrimEditorEvent.Saved(
                        outputPath = result.outputPath,
                        mode = state.mode,
                        files = result.files,
                        tagsLost = result.tagsLost,
                        movedLyrics = result.movedLyrics,
                    )

                is TrimResult.Failed -> TrimEditorEvent.Failed(result.reason)

                is TrimResult.NeedsConsent, null -> null
            }
            _state.update { it.copy(saving = false) }
            event?.let { _events.emit(it) }
        }
    }

    /** Renders the result into the cache and hands it over, leaving the file and the library as they are. */
    fun share() {
        val state = _state.value
        val track = state.track ?: return
        if (state.busy || !state.ready) return
        preview.stop()
        _state.update { it.copy(sharing = true) }
        viewModelScope.launch {
            val result = audioTrimmer.renderForSharing(track.id, track.filePath, state.plan, state.sourceVersion)
            val event = when (result) {
                is TrimResult.Done -> TrimEditorEvent.ReadyToShare(result.outputPath)
                is TrimResult.Failed -> TrimEditorEvent.Failed(result.reason)
                is TrimResult.NeedsConsent -> null
            }
            _state.update { it.copy(sharing = false) }
            event?.let { _events.emit(it) }
        }
    }

    /** Frees the preview player and the fine waveform. */
    fun close() {
        preview.release()
        detailJob?.cancel()
        supportJob?.cancel()
        _detailedPeaks.value = null
    }

    override fun onCleared() {
        close()
    }

    private fun positionOf(state: TrimEditorState, handle: TrimHandle): Long = when (handle) {
        TrimHandle.Start -> state.startMs
        TrimHandle.End -> state.endMs
        is TrimHandle.CutStart -> state.cuts.getOrNull(handle.index)?.first ?: state.startMs
        is TrimHandle.CutEnd -> state.cuts.getOrNull(handle.index)?.last ?: state.endMs
    }

    private fun TrimEditorState.withCut(index: Int, change: (LongRange) -> LongRange): TrimEditorState {
        val cut = cuts.getOrNull(index) ?: return this
        return copy(cuts = cuts.toMutableList().also { it[index] = change(cut) })
    }

    private data class NudgeGroup(val handle: TrimHandle)

    private companion object {
        const val MIN_KEPT_MS = 100L
        const val DEFAULT_CUT_MS = 5_000L
    }
}

/** The scan's minimum track length in milliseconds, read where a trim result is judged against it. */
internal fun UserPreferencesRepository.libraryMinMs(scope: CoroutineScope): StateFlow<Long> =
    scannerPreferences.map { it.toScanRequest().minDurationMs }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0L)

private const val STOP_TIMEOUT_MS = 5_000L
