package dev.loklifay.kitsu.ui.viewmodels

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.isLibraryTrack
import dev.loklifay.kitsu.domain.model.ownsFile
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.CachedLyricsVersion
import dev.loklifay.kitsu.domain.service.LyricsExport
import dev.loklifay.kitsu.domain.service.LyricsLine
import dev.loklifay.kitsu.domain.service.LyricsOrigin
import dev.loklifay.kitsu.domain.service.LyricsParserService
import dev.loklifay.kitsu.domain.service.LyricsRomanizer
import dev.loklifay.kitsu.domain.service.LyricsSearchResult
import dev.loklifay.kitsu.domain.service.LyricsService
import dev.loklifay.kitsu.domain.service.LyricsSubmission
import dev.loklifay.kitsu.domain.service.PublishOutcome
import dev.loklifay.kitsu.domain.service.RelocatedFiles
import dev.loklifay.kitsu.domain.service.ResolvedLyrics
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.domain.service.UserLyrics
import dev.loklifay.kitsu.domain.service.shiftedEarlier
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The lyrics view model, resolved against the activity so the player's reading panel and the editing
 * route share the same lines.
 */
@Composable
fun sharedLyricsViewModel(): LyricsViewModel {
    val owner = LocalActivity.current as? ViewModelStoreOwner
    return if (owner != null) hiltViewModel(owner) else hiltViewModel()
}

/** What the editing route is open for. */
enum class LyricsEditorMode { EDIT, SYNC, SEARCH }

/**
 * How the lines are drawn: size in percent of the default, "center" or "start" alignment,
 * and the translation and Latin lines under each line where the text has them.
 */
data class LyricsDisplay(
    val textSizePercent: Int = DEFAULT_TEXT_SIZE,
    val alignment: String = LyricsAlignment.CENTER,
    val showTranslation: Boolean = true,
    val romanize: Boolean = false,
)

/**
 * The lines as the panel draws them, one for one with the loaded ones, and what the text can show besides.
 * [source] is the list they were made from; they are stale until it is the loaded list.
 */
data class ShownLyrics(
    val source: List<LyricsLine> = emptyList(),
    val lines: List<LyricsLine> = emptyList(),
    val hasTranslation: Boolean = false,
    val canRomanize: Boolean = false,
)

object LyricsAlignment {
    const val CENTER = "center"
    const val START = "start"
}

/**
 * How far a result's length is from the file's, in whole seconds (positive: the upload is longer).
 * Null when LRCLIB gave no length or the file's is unknown.
 */
fun durationDeltaSeconds(resultSeconds: Double?, trackDurationMs: Long): Int? {
    if (resultSeconds == null || trackDurationMs <= 0) return null
    return (resultSeconds - trackDurationMs / MILLIS_PER_SECOND).roundToInt()
}

@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val playbackManager: PlaybackManager,
    private val lyricsParser: LyricsParserService,
    private val lyricsService: LyricsService,
    private val lyricsResolver: TrackLyricsResolver,
    private val lyricsExport: LyricsExport,
    private val romanizer: LyricsRomanizer,
    private val userLyrics: UserLyrics,
    private val relocatedFiles: RelocatedFiles,
    private val trackRepository: TrackRepository,
    offsets: LyricsOffsetDao,
    private val preferences: UserPreferencesRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val playbackState = playbackManager.playbackState

    private val _lyricsLines = MutableStateFlow<List<LyricsLine>>(emptyList())
    val lyricsLines: StateFlow<List<LyricsLine>> = _lyricsLines.asStateFlow()

    private val _currentLineIndex = MutableStateFlow(-1)
    val currentLineIndex: StateFlow<Int> = _currentLineIndex.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _editState = MutableStateFlow(LyricsEditState())
    val editState: StateFlow<LyricsEditState> = _editState.asStateFlow()

    private val _lyricsSource = MutableStateFlow(LyricsSource.NONE)
    val lyricsSource: StateFlow<LyricsSource> = _lyricsSource.asStateFlow()

    private val _searchResults = MutableStateFlow<List<LyricsSearchResult>>(emptyList())
    val searchResults: StateFlow<List<LyricsSearchResult>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    /** Distinguishes a failed lookup from one that found nothing. */
    private val _searchFailed = MutableStateFlow(false)
    val searchFailed: StateFlow<Boolean> = _searchFailed.asStateFlow()

    /** Snapshot state, not a flow: a text field echoed through a StateFlow drops fast keystrokes. */
    var searchQuery by mutableStateOf("")

    /** The text being edited; snapshot state like [searchQuery]. */
    var editText by mutableStateOf("")

    /** What [editText] started from, to detect unsaved changes. */
    private var originalEditText by mutableStateOf("")

    /** Only lines the user timed here, line by line, are offered to LRCLIB. */
    private val _canPublish = MutableStateFlow(false)
    val canPublish: StateFlow<Boolean> = _canPublish.asStateFlow()

    private val _isPublishing = MutableStateFlow(false)
    val isPublishing: StateFlow<Boolean> = _isPublishing.asStateFlow()

    /** The user's own version needs a library row; a stream or an opened file has none. */
    private val _canEdit = MutableStateFlow(false)
    val canEdit: StateFlow<Boolean> = _canEdit.asStateFlow()

    /** An `.lrc` goes beside the audio file, which a cue track shares with the rest of its image. */
    private val _canExportLrc = MutableStateFlow(false)
    val canExportLrc: StateFlow<Boolean> = _canExportLrc.asStateFlow()

    private val _events = MutableSharedFlow<LyricsEvent>()
    val events = _events.asSharedFlow()

    val display: StateFlow<LyricsDisplay> = combine(
        preferences.preferenceFlow(PreferenceKeys.LYRICS_TEXT_SIZE, DEFAULT_TEXT_SIZE),
        preferences.preferenceFlow(PreferenceKeys.LYRICS_ALIGNMENT, LyricsAlignment.CENTER),
        preferences.preferenceFlow(PreferenceKeys.LYRICS_SHOW_TRANSLATION, true),
        preferences.preferenceFlow(PreferenceKeys.LYRICS_ROMANIZE, false),
    ) { size, alignment, translation, romanize -> LyricsDisplay(size, alignment, translation, romanize) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), LyricsDisplay())

    @OptIn(ExperimentalCoroutinesApi::class)
    val shownLyrics: StateFlow<ShownLyrics> = combine(
        _lyricsLines,
        display.map { it.showTranslation to it.romanize }.distinctUntilChanged(),
    ) { lines, toggles -> lines to toggles }
        .mapLatest { (lines, toggles) ->
            val (showTranslation, romanize) = toggles
            val canRomanize = romanizer.canRomanize(lines)
            val translated = if (showTranslation) lines else lines.map { it.copy(translation = null) }
            ShownLyrics(
                source = lines,
                lines = if (romanize && canRomanize) romanizer.romanize(translated) else translated,
                hasTranslation = lines.any { it.translation != null },
                canRomanize = canRomanize,
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), ShownLyrics())

    /**
     * Live playback position, kept apart from [playbackState] so the word-by-word highlight
     * reads it inside a single line and the list does not recompose on every tick.
     */
    val positionMs: StateFlow<Long> = playbackManager.positionMs

    /**
     * The track the shown lines belong to; a lookup finishing after a skip must not overwrite them.
     * An open editor stays on it after a skip, and the panel follows playback once the editor closes.
     */
    private val _loadedTrack = MutableStateFlow<Track?>(null)
    val shownTrack: StateFlow<Track?> = _loadedTrack.asStateFlow()
    private val loadedTrack: Track? get() = _loadedTrack.value
    private var hasLoaded = false

    /**
     * The timeline index of the track a sync is frozen on, nearest the playing item in playback order;
     * null while that track plays or once the queue no longer holds it.
     */
    val syncedTrackQueueIndex: StateFlow<Int?> = combine(
        _editState.map { it.isSyncing }.distinctUntilChanged(),
        _loadedTrack.map { it?.id }.distinctUntilChanged(),
        playbackState.distinctUntilChanged(::sameQueuePlace),
    ) { syncing, trackId, state ->
        if (!syncing || trackId == null || state.currentTrack?.id == trackId) {
            null
        } else {
            nearestQueueIndexOf(trackId, state.currentIndex)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    /** A change to the loaded track's own version arrived while the editor was open. */
    private var reloadPending = false
    private var lyricsJob: Job? = null
    private var searchJob: Job? = null
    private val ownWrites = OwnLyricsWrites()

    /** The offset and the lines moved one by one; see [LyricsTiming]. */
    val timing = LyricsTiming(
        scope = viewModelScope,
        ioDispatcher = ioDispatcher,
        offsets = offsets,
        playbackManager = playbackManager,
        lines = _lyricsLines,
        trackId = { loadedTrack?.id },
        snapshot = ::snapshot,
        commit = ::commitUserLines,
        events = _events,
    )

    /** Tap sync on the shown lines; see [LyricsSync]. */
    val sync = LyricsSync(
        lines = _lyricsLines,
        livePositionMs = timing::livePositionMs,
        seekTo = playbackManager::seekTo,
        playsSyncedTrack = ::playsLoadedTrack,
        finish = { lines, everyLine ->
            commitUserLines(lines)
            // The taps were timed against the audio itself, so nothing is left to move.
            timing.setOffset(0L)
            _canPublish.value = everyLine
            _editState.update { it.copy(isSyncing = false) }
        },
    )

    /** A `.lrc` beside the track written after the user's own version, which that version hides. */
    private val _newerLrc = MutableStateFlow(false)
    val newerLrc: StateFlow<Boolean> = _newerLrc.asStateFlow()

    /** How long the file is, which a search result's length is compared against. */
    val trackDurationMs: Long get() = loadedTrack?.duration ?: 0L

    init {
        // Changes of the loaded track's own version by other writers: a trim, an undo, an import, the Wi-Fi API.
        viewModelScope.launch {
            // Buffered: a full `changes` would block the write this waits for.
            val changes = userLyrics.changes.filter { loadedTrack?.id == it.trackId }.buffer(Channel.UNLIMITED)
            changes.collect { change ->
                val trackId = change.trackId
                val stored = ownWrites.readSettled { userLyrics.stored(trackId) }
                // The read suspends; a skip during it loads another track.
                val track = loadedTrack?.takeIf { it.id == trackId } ?: return@collect
                val own = userLyrics.read(stored)
                val shownIsOwn = _lyricsSource.value == LyricsSource.USER
                val outdated = if (stored != null && own != null) {
                    !shownIsOwn || !userLyrics.holds(stored, _lyricsLines.value)
                } else {
                    shownIsOwn
                }
                when {
                    !outdated && !change.withOffset -> Unit

                    // The editor keeps its draft; the panel catches up once it closes.
                    _editState.value.isOpen -> reloadPending = true

                    !outdated -> timing.load(trackId)

                    own != null -> {
                        replaceText(own, LyricsSource.USER)
                        _newerLrc.value = false
                        if (change.withOffset) timing.load(trackId)
                    }

                    else -> loadLyricsForTrack(track)
                }
            }
        }

        // A move or rename keeps the id: the shown lines stay, later lookups and writes go to the new path.
        viewModelScope.launch {
            relocatedFiles.events.collect { relocation ->
                val moved = loadedTrack?.takeIf { relocation.covers(it.id, it.filePath) } ?: return@collect
                val fresh = trackRepository.getByIds(listOf(moved.id)).singleOrNull() ?: return@collect
                _loadedTrack.update { current -> if (current?.id == fresh.id) fresh else current }
            }
        }

        // This view model lives as long as the activity; lookups can hit the network, so they run only
        // while a panel or the editor shows the lyrics.
        viewModelScope.launch {
            _lyricsLines.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collectLatest { watched ->
                    if (!watched) return@collectLatest
                    combine(
                        playbackState.distinctUntilChangedBy { it.currentTrack?.id },
                        _editState.map { it.isOpen }.distinctUntilChanged(),
                    ) { state, editorOpen -> state.currentTrack to editorOpen }
                        .collect { (track, editorOpen) ->
                            if (editorOpen) return@collect
                            if (!hasLoaded || reloadPending || track?.id != loadedTrack?.id) loadLyricsForTrack(track)
                        }
                }
        }

        // Only while the screen reads the index; the position ticks four times a second regardless.
        // Retimed lines move the index too, paused or not.
        viewModelScope.launch {
            _currentLineIndex.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collectLatest { watched ->
                    if (!watched) return@collectLatest
                    combine(_lyricsLines, playbackManager.positionMs, timing.offsetMs) { lines, position, offset ->
                        if (lines.isEmpty()) -1 else lyricsParser.findCurrentLineIndex(lines, position + offset)
                    }.collect { index -> _currentLineIndex.value = index }
                }
        }
    }

    /** Stores whatever [changed] differs in from what is shown now. */
    fun updateDisplay(changed: LyricsDisplay) {
        val current = display.value
        viewModelScope.launch {
            if (changed.textSizePercent != current.textSizePercent) {
                preferences.updatePreference(
                    PreferenceKeys.LYRICS_TEXT_SIZE,
                    changed.textSizePercent.coerceIn(MIN_TEXT_SIZE, MAX_TEXT_SIZE),
                )
            }
            if (changed.alignment != current.alignment) {
                preferences.updatePreference(PreferenceKeys.LYRICS_ALIGNMENT, changed.alignment)
            }
            if (changed.showTranslation != current.showTranslation) {
                preferences.updatePreference(PreferenceKeys.LYRICS_SHOW_TRANSLATION, changed.showTranslation)
            }
            if (changed.romanize != current.romanize) {
                preferences.updatePreference(PreferenceKeys.LYRICS_ROMANIZE, changed.romanize)
            }
        }
    }

    /** Sets the editor's [mode] before the route opens, so its first frame draws that mode. */
    fun openEditor(mode: LyricsEditorMode) {
        when (mode) {
            LyricsEditorMode.EDIT -> {
                editText = lyricsParser.editableText(_lyricsLines.value)
                originalEditText = editText
                _editState.value = LyricsEditState(isEditing = true)
            }

            LyricsEditorMode.SYNC -> {
                sync.begin(timing.offsetMs.value)
                _editState.value = LyricsEditState(isSyncing = true)
            }

            LyricsEditorMode.SEARCH -> {
                val track = loadedTrack
                searchQuery = "${track?.title.orEmpty()} ${track?.artist.orEmpty()}".trim()
                _searchResults.value = emptyList()
                _searchFailed.value = false
                _editState.value = LyricsEditState(isSearchOpen = true)
                performSearch()
            }
        }
    }

    /** Whether leaving the editor now would lose typed text or taps already made. */
    val hasUnsavedChanges: Boolean
        get() {
            val state = _editState.value
            return (state.isEditing && editText != originalEditText) || (state.isSyncing && sync.hasTaps)
        }

    fun closeEditor() {
        if (_editState.value.isSyncing) sync.abandon()
        editText = ""
        originalEditText = ""
        _searchResults.value = emptyList()
        _searchFailed.value = false
        _editState.value = LyricsEditState()
    }

    @Suppress("TooGenericExceptionCaught") // a provider that is down must not take the screen with it
    fun searchOnline() {
        val track = loadedTrack ?: return
        launchLyricsWork {
            try {
                val before = _lyricsLines.value
                val found = lyricsResolver.refreshOnline(track)?.takeIf { it.lines.isNotEmpty() }
                if (found == null) return@launchLyricsWork
                ownWrites.run {
                    show(found)
                    // An online refresh replaces the user's version, and the offset was set against the old text.
                    if (found.lines != before) {
                        userLyrics.clear(track.id)
                        timing.setOffset(0L)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Online lyrics lookup failed for ${track.title}", e, ErrorCategory.NETWORK)
            }
        }
    }

    fun performSearch() {
        val query = searchQuery.trim()
        if (query.isEmpty()) return

        search("query \"$query\"") { lyricsService.searchLyrics(query) }
    }

    @Suppress("TooGenericExceptionCaught") // a timeout or a malformed answer is a failed search
    private fun search(described: String, lookup: suspend () -> List<LyricsSearchResult>) {
        searchJob?.cancel()
        _isSearching.value = true
        _searchFailed.value = false
        searchJob = viewModelScope.launch(ioDispatcher) {
            try {
                _searchResults.value = lookup()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Lyrics search failed for $described", e, ErrorCategory.NETWORK)
                _searchResults.value = emptyList()
                _searchFailed.value = true
            } finally {
                if (isActive) _isSearching.value = false
            }
        }
    }

    /** The opening lines of a result, stripped of timestamps, for its preview. */
    fun previewLines(result: LyricsSearchResult): List<String> {
        val lines = lyricsParser.linesOf(result.syncedLyrics, result.plainLyrics)
        return lines.map { it.text }.filter { it.isNotBlank() }.take(PREVIEW_LINES)
    }

    @Suppress("TooGenericExceptionCaught") // fetching the picked text can fail; the panel just stays
    fun selectSearchResult(result: LyricsSearchResult) {
        val track = loadedTrack ?: return
        launchLyricsWork {
            try {
                val picked = lyricsService.selectSearchResult(
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationMs = track.duration,
                    result = result,
                )
                val before = snapshot().copy(cache = picked.replaced)
                val lines = lyricsParser.linesOf(picked.result.syncedLyrics, picked.result.plainLyrics)
                ownWrites.run {
                    replaceText(lines, if (lines.isEmpty()) LyricsSource.NONE else LyricsSource.ONLINE)
                    userLyrics.clear(track.id)
                    timing.setOffset(0L)
                }
                _searchResults.value = emptyList()
                _editState.update { it.copy(isSearchOpen = false) }
                _events.emit(LyricsEvent.Undoable(LyricsChange.Applied, before))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Applying the picked lyrics failed: ${result.trackName}", e, ErrorCategory.NETWORK)
            }
        }
    }

    /**
     * Restores the lyrics as [snapshot] caught them, the user's own version and the cached answer included.
     * The undo toast outlives a skip, so this targets the snapshot's track and shows only while it is loaded.
     */
    fun restore(snapshot: LyricsSnapshot) {
        val trackId = snapshot.trackId.takeIf { it > 0 } ?: return
        if (loadedTrack?.id == trackId) replaceText(snapshot.lines, snapshot.source, snapshot.canPublish)
        timing.setOffsetFor(trackId, snapshot.offsetMs)
        writeOwn {
            snapshot.cache?.let { lyricsService.restoreVersion(it) }
            if (snapshot.source == LyricsSource.USER) {
                userLyrics.save(trackId, snapshot.lines)
            } else {
                userLyrics.clear(trackId)
                true
            }
        }
    }

    /** Drops the user's own version; the change it announces reloads what the track had before it. */
    fun revertToSource() {
        val trackId = loadedTrack?.id ?: return
        if (_lyricsSource.value != LyricsSource.USER) return
        val before = snapshot()
        _newerLrc.value = false
        viewModelScope.launch {
            ownWrites.run { userLyrics.clear(trackId) }
            _events.emit(LyricsEvent.Undoable(LyricsChange.Reverted, before))
        }
    }

    /** Keeps the user's own version over the newer `.lrc`, and stops offering that file. */
    fun keepOwnLyrics() {
        val trackId = loadedTrack?.id ?: return
        _newerLrc.value = false
        viewModelScope.launch { userLyrics.keep(trackId) }
    }

    /**
     * Empty text drops the user's own version, so the track falls back to its `.lrc`, tags or LRCLIB.
     * The editor stays open when the track has left the library.
     */
    fun saveEditedLyrics() {
        val trackId = loadedTrack?.id?.takeIf { _editState.value.isEditing } ?: return
        val lines = lyricsParser.parseEditedText(editText)
        writeOwn {
            if (lines.isEmpty()) {
                userLyrics.clear(trackId)
            } else {
                if (!userLyrics.save(trackId, lines)) return@writeOwn false
                if (loadedTrack?.id == trackId) replaceText(lines, LyricsSource.USER)
                timing.setOffsetFor(trackId, 0L)
            }
            closeEditor()
            true
        }
    }

    /**
     * The offset goes into the file's timestamps and is dropped with the user's version, or it would apply twice.
     * Lines, offset or version changed while the file was written stay as they are now.
     */
    fun exportLrc() {
        val track = loadedTrack?.takeIf { it.ownsFile }
        val offsetMs = timing.offsetMs.value
        val shown = _lyricsLines.value
        val lines = shown.map { it.shiftedEarlier(offsetMs) }
        val fromUserVersion = _lyricsSource.value == LyricsSource.USER
        viewModelScope.launch {
            val writtenPath = if (track == null || lines.isEmpty()) {
                null
            } else {
                withContext(ioDispatcher) { lyricsExport.write(track.id, lyricsParser.generateLrc(lines)) }
            }
            if (writtenPath != null && track != null) {
                // After a skip the shown lines are another track's, and this track's can no longer change here.
                val loaded = loadedTrack?.id == track.id
                if (!loaded || _lyricsLines.value == shown) {
                    if (loaded && offsetMs != 0L && timing.offsetMs.value == offsetMs) {
                        replaceText(lines, _lyricsSource.value, _canPublish.value)
                    }
                    timing.clearOffsetIf(track.id, offsetMs)
                }
                if (fromUserVersion) ownWrites.run { userLyrics.clearIfStill(track.id, shown) }
            }
            _events.emit(if (writtenPath == null) LyricsEvent.ExportFailed else LyricsEvent.ExportSuccess)
        }
    }

    fun publishToLrclib() {
        val track = loadedTrack ?: return
        val lines = _lyricsLines.value.map { it.shiftedEarlier(timing.offsetMs.value) }
        if (!_canPublish.value || lines.isEmpty() || _isPublishing.value) return
        _isPublishing.value = true
        viewModelScope.launch {
            val outcome = try {
                lyricsService.publish(
                    LyricsSubmission(
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        durationMs = track.duration,
                        // LRCLIB holds only the song's own words, not the user's translation.
                        syncedLyrics = lyricsParser.generateLrc(lines, songOnly = true),
                        plainLyrics = lines.joinToString("\n") { it.text },
                    ),
                )
            } finally {
                _isPublishing.value = false
            }
            if (outcome == PublishOutcome.Published && loadedTrack?.id == track.id) _canPublish.value = false
            _events.emit(LyricsEvent.Published(outcome))
        }
    }

    fun seekToLine(line: LyricsLine) {
        playbackManager.seekTo(timing.seekTarget(line))
    }

    /** Plays the synced track again from the line under the pointer, which lifts the freeze. */
    fun returnToSyncedTrack() {
        val index = syncedTrackQueueIndex.value ?: return
        playbackManager.seekTo(index, sync.resumePositionMs())
    }

    /** Ties go to the earlier occurrence, the one a skip forward left behind. */
    private fun nearestQueueIndexOf(trackId: Long, currentIndex: Int): Int? {
        val entries = playbackManager.queue.getQueueEntries()
        val mediaId = trackId.toString()
        val current = entries.indexOfFirst { it.timelineIndex == currentIndex }.coerceAtLeast(0)
        return entries.withIndex()
            .filter { it.value.mediaItem.mediaId == mediaId }
            .minByOrNull { abs(it.index - current) }
            ?.value
            ?.timelineIndex
    }

    /** Replaces a running lookup, whose answer would belong to another track. */
    private fun launchLyricsWork(block: suspend CoroutineScope.() -> Unit) {
        lyricsJob?.cancel()
        _isLoading.value = true
        lyricsJob = viewModelScope.launch(ioDispatcher) {
            try {
                block()
            } finally {
                if (isActive) _isLoading.value = false
            }
        }
    }

    /** Whatever the resolver finds first: the user's own version, the file's `.lrc`, its tags, then LRCLIB. */
    @Suppress("TooGenericExceptionCaught") // an unreadable file or provider leaves the screen empty
    private fun loadLyricsForTrack(track: Track?) {
        _loadedTrack.value = track
        _canEdit.value = track?.isLibraryTrack == true
        _canExportLrc.value = track != null && track.isLibraryTrack && track.ownsFile
        hasLoaded = true
        reloadPending = false
        replaceText(emptyList(), LyricsSource.NONE)
        timing.forget()
        _newerLrc.value = false
        if (track == null || track.filePath.isEmpty()) {
            lyricsJob?.cancel()
            _isLoading.value = false
            return
        }

        launchLyricsWork {
            try {
                timing.load(track.id)
                lyricsResolver.resolve(track)?.let(::show)
                if (_lyricsSource.value == LyricsSource.USER) _newerLrc.value = lyricsResolver.hasNewerSidecar(track)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Loading lyrics for ${track.filePath} failed", e)
            }
        }
    }

    private fun show(resolved: ResolvedLyrics) {
        // An answer with no lines (LRCLIB knows the track but holds no text) is not a source to name.
        val source = when {
            resolved.origin == LyricsOrigin.USER -> LyricsSource.USER
            resolved.lines.isEmpty() -> LyricsSource.NONE
            resolved.origin == LyricsOrigin.LOCAL_FILE -> LyricsSource.LOCAL_FILE
            resolved.origin == LyricsOrigin.EMBEDDED -> LyricsSource.EMBEDDED
            else -> LyricsSource.ONLINE
        }
        replaceText(resolved.lines, source)
    }

    /** Replaces the shown text and drops what was held or timed for publishing. */
    private fun replaceText(lines: List<LyricsLine>, source: LyricsSource, canPublish: Boolean = false) {
        _canPublish.value = canPublish
        timing.release()
        if (lines != _lyricsLines.value) _currentLineIndex.value = -1
        _lyricsLines.value = lines
        _lyricsSource.value = source
    }

    /** Whether the position belongs to the loaded track, which an open editor keeps after a skip. */
    private fun playsLoadedTrack(): Boolean {
        val live = playbackManager.livePosition()
        val playingId = if (live != null) live.mediaId?.toLongOrNull() else playbackState.value.currentTrack?.id
        return playingId != null && playingId == loadedTrack?.id
    }

    private fun snapshot(): LyricsSnapshot = LyricsSnapshot(
        trackId = loadedTrack?.id ?: 0L,
        lines = _lyricsLines.value,
        source = _lyricsSource.value,
        canPublish = _canPublish.value,
        offsetMs = timing.offsetMs.value,
    )

    /** Lines the user made become the track's own version, which every later load prefers. */
    private fun commitUserLines(lines: List<LyricsLine>) {
        _lyricsLines.value = lines
        _lyricsSource.value = LyricsSource.USER
        val trackId = loadedTrack?.id ?: return
        writeOwn { userLyrics.save(trackId, lines) }
    }

    /** Undispatched, so the write counts as under way as soon as the shown lines change. */
    private fun writeOwn(write: suspend () -> Boolean) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (!ownWrites.run(write)) _events.emit(LyricsEvent.NotSaved)
        }
    }
}

private fun LyricsParserService.linesOf(syncedLyrics: String?, plainLyrics: String?): List<LyricsLine> = when {
    syncedLyrics != null -> parseLrc(syncedLyrics)
    plainLyrics != null -> parsePlainText(plainLyrics)
    else -> emptyList()
}

private fun sameQueuePlace(old: PlaybackState, new: PlaybackState): Boolean =
    old.currentTrack?.id == new.currentTrack?.id &&
        old.currentIndex == new.currentIndex &&
        old.queueVersion == new.queueVersion &&
        old.queueSize == new.queueSize &&
        old.shuffleEnabled == new.shuffleEnabled

/** The lyrics as they were before a change the user may take back. */
data class LyricsSnapshot(
    val trackId: Long,
    val lines: List<LyricsLine>,
    val source: LyricsSource,
    val canPublish: Boolean,
    val offsetMs: Long,
    /** The cached online answers a pick replaced. */
    val cache: CachedLyricsVersion? = null,
)

/** What an undoable change did, for the words of its toast. */
sealed interface LyricsChange {
    data object Applied : LyricsChange
    data object Reverted : LyricsChange
    data object LinesRetimed : LyricsChange
    data class Offset(val offsetMs: Long) : LyricsChange
}

sealed interface LyricsEvent {
    data object ExportSuccess : LyricsEvent
    data object ExportFailed : LyricsEvent

    /** The track has left the library. */
    data object NotSaved : LyricsEvent
    data class Published(val outcome: PublishOutcome) : LyricsEvent
    data class Undoable(val change: LyricsChange, val before: LyricsSnapshot) : LyricsEvent
}

data class LyricsEditState(
    val isEditing: Boolean = false,
    val isSyncing: Boolean = false,
    val isSearchOpen: Boolean = false,
) {
    val isOpen: Boolean get() = isEditing || isSyncing || isSearchOpen
}

enum class LyricsSource {
    NONE,
    LOCAL_FILE,
    EMBEDDED,
    ONLINE,

    /** Typed, tap-synced, retimed or carried through a trim: the track's own version, kept in the library. */
    USER,
}

private const val TAG = "LyricsViewModel"
private const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
private const val DEFAULT_TEXT_SIZE = 100
const val MIN_LYRICS_TEXT_SIZE = 70
const val MAX_LYRICS_TEXT_SIZE = 160
private const val MIN_TEXT_SIZE = MIN_LYRICS_TEXT_SIZE
private const val MAX_TEXT_SIZE = MAX_LYRICS_TEXT_SIZE
private const val PREVIEW_LINES = 3
private const val MILLIS_PER_SECOND = 1_000.0
