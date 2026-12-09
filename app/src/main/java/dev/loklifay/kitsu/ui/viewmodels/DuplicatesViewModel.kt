package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.di.DefaultDispatcher
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.DuplicateFinder
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.KeepRule
import dev.loklifay.kitsu.domain.service.copiesToDelete
import dev.loklifay.kitsu.domain.service.copyFolders
import dev.loklifay.kitsu.service.PlaybackManager
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which question the screen is asking of the library. */
enum class DuplicateMode { TAGS, CONTENT }

/** Progress of a content scan; [total] is 0 while nothing is running. */
data class DuplicateScanState(val running: Boolean = false, val done: Int = 0, val total: Int = 0)

/** A set of copies still in the library; [key] stays the same while copies are deleted from it. */
data class DuplicateGroup(val key: Long, val tracks: List<Track>)

/** Copies a keep rule marked for deletion, still open to correction one copy at a time. */
data class DeletionPlan(val rule: KeepRule, val folder: String?, val marked: Set<Long>)

@HiltViewModel
class DuplicatesViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val trackRepository: TrackRepository,
    private val duplicateFinder: DuplicateFinder,
    playbackManager: PlaybackManager,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val audition = FileAudition(context, viewModelScope, playbackManager::pause)

    private val _mode = MutableStateFlow(DuplicateMode.TAGS)
    val mode: StateFlow<DuplicateMode> = _mode.asStateFlow()

    private val found = MutableStateFlow<List<List<Track>>>(emptyList())

    /**
     * The groups found, less every copy that has left the library since.
     * A deletion removes the row when done; a declined system dialog leaves it.
     */
    val groups: StateFlow<List<DuplicateGroup>> =
        combine(found, trackRepository.getAllTrackIds()) { groups, ids ->
            val present = ids.toHashSet()
            groups.mapNotNull { group ->
                group.filter { it.id in present }
                    .takeIf { it.size > 1 }
                    ?.let { DuplicateGroup(key = group.first().id, tracks = it) }
            }
        }
            .flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val proposedPlan = MutableStateFlow<DeletionPlan?>(null)

    /** The plan, less the copies that have already left the library. */
    val plan: StateFlow<DeletionPlan?> = combine(proposedPlan, groups) { plan, current ->
        plan?.let {
            val present = current.flatMap { group -> group.tracks.map(Track::id) }.toHashSet()
            it.copy(marked = it.marked.filterTo(HashSet()) { id -> id in present })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** The folders copies live in, for "keep the copy in this folder". */
    val folders: StateFlow<List<String>> = groups
        .map { current -> copyFolders(current.map(DuplicateGroup::tracks)) }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun planBy(rule: KeepRule, folder: String? = null) {
        val marked = copiesToDelete(groups.value.map(DuplicateGroup::tracks), rule, folder)
        proposedPlan.value = DeletionPlan(rule, folder, marked)
    }

    /** Flips one copy's mark; the last unmarked copy of a group cannot be marked, so a group never empties. */
    fun toggleMark(group: DuplicateGroup, trackId: Long) {
        val plan = proposedPlan.value ?: return
        val marked = plan.marked
        val next = when {
            trackId in marked -> marked - trackId
            group.tracks.count { it.id !in marked } > 1 -> marked + trackId
            else -> return
        }
        proposedPlan.value = plan.copy(marked = next)
    }

    fun cancelPlan() {
        proposedPlan.value = null
    }

    private var searchJob: Job? = null

    private val _scanState = MutableStateFlow(DuplicateScanState())
    val scanState: StateFlow<DuplicateScanState> = _scanState.asStateFlow()

    init {
        search(DuplicateMode.TAGS)
    }

    fun search(mode: DuplicateMode) {
        _mode.value = mode
        proposedPlan.value = null
        found.value = emptyList()
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _scanState.value = DuplicateScanState(running = true)
            found.value = when (mode) {
                DuplicateMode.TAGS -> trackRepository.getDuplicateCandidates().first().let { candidates ->
                    withContext(defaultDispatcher) { duplicateFinder.groupByTags(candidates) }
                }

                DuplicateMode.CONTENT -> scanContent()
            }
            _scanState.value = DuplicateScanState()
        }
    }

    /**
     * Hands [tracks] to [delete], except in a search by file the copies of a group that no longer has identical
     * bytes; [onChanged] gets how many were kept back.
     */
    fun deleteCopies(
        tracks: List<Track>,
        delete: (List<Track>, Map<String, FileVersion>) -> Unit,
        onChanged: (Int) -> Unit,
    ) {
        if (_mode.value != DuplicateMode.CONTENT) {
            delete(tracks, emptyMap())
            return
        }
        val going = tracks.mapTo(HashSet(), Track::id)
        val affected = groups.value.filter { group -> group.tracks.any { it.id in going } }
        viewModelScope.launch {
            // The compared versions go along; the delete rechecks them under each file's lock and keeps a trimmed copy.
            val checked = withContext(Dispatchers.IO) {
                affected.mapNotNull { group -> duplicateFinder.identicalVersions(group.tracks)?.let { group to it } }
            }
            val confirmed = checked.flatMap { (group, _) -> group.tracks.filter { it.id in going } }
            if (confirmed.size < tracks.size) onChanged(tracks.size - confirmed.size)
            val versions = checked.fold(emptyMap<String, FileVersion>()) { all, (_, group) -> all + group }
            if (confirmed.isNotEmpty()) delete(confirmed, versions)
        }
    }

    override fun onCleared() {
        audition.release()
    }

    private suspend fun scanContent(): List<List<Track>> {
        val tracks = trackRepository.getTrackList()
        return withContext(Dispatchers.IO) {
            duplicateFinder.groupByContent(tracks) { done, total ->
                _scanState.value = DuplicateScanState(running = true, done = done, total = total)
            }
        }
    }
}

private const val STOP_TIMEOUT_MS = 5000L
