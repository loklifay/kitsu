package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.playlist.ImportMatch
import dev.loklifay.kitsu.data.playlist.MatchConfidence
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.PlaylistImportService
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One row of the import screen: what the file said, what it was matched to, and whether it is in. */
data class ImportRow(val id: Int, val match: ImportMatch, val included: Boolean) {
    val track: Track? get() = match.track
    val isMatched: Boolean get() = match.track != null
    val isUncertain: Boolean get() = match.confidence == MatchConfidence.MEDIUM
}

sealed interface ImportState {
    data object Loading : ImportState
    data class Ready(val rows: List<ImportRow>) : ImportState
    data object Failed : ImportState
}

sealed interface ImportEvent {
    data class Created(val playlistId: Long) : ImportEvent
    data class AddedToExisting(val playlistId: Long, val count: Int) : ImportEvent
    data object UnmatchedExported : ImportEvent
    data object Error : ImportEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlaylistImportViewModel @Inject constructor(
    private val importService: PlaylistImportService,
    private val trackRepository: TrackRepository,
    playlistRepository: PlaylistRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<ImportState>(ImportState.Loading)
    val state: StateFlow<ImportState> = _state.asStateFlow()

    private val _name = MutableStateFlow("")
    val name: StateFlow<String> = _name.asStateFlow()

    private val _sourceLabel = MutableStateFlow("")
    val sourceLabel: StateFlow<String> = _sourceLabel.asStateFlow()

    private val _events = MutableStateFlow<ImportEvent?>(null)
    val events: StateFlow<ImportEvent?> = _events.asStateFlow()

    /** Rows the manual picker is currently open for. */
    private val _pickingFor = MutableStateFlow<Int?>(null)
    val pickingFor: StateFlow<Int?> = _pickingFor.asStateFlow()

    private val _pickerQuery = MutableStateFlow("")
    val pickerQuery: StateFlow<String> = _pickerQuery.asStateFlow()

    /** Follows the settled query, so a slow search for an older query cannot land last. */
    val pickerResults: StateFlow<List<Track>> = _pickerQuery.settledQuery()
        .mapLatest { query ->
            if (query.isBlank()) {
                emptyList()
            } else {
                trackRepository.searchMatches(query, PICKER_LIMIT).first().map { it.track }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val playlists: StateFlow<List<Playlist>> = playlistRepository.getUserPlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private var loadedUri: Uri? = null

    fun load(uri: Uri) {
        if (loadedUri == uri) return
        loadedUri = uri
        _state.value = ImportState.Loading
        launchReporting("Parsing $uri", onFailure = { _state.value = ImportState.Failed }) {
            val parsed = importService.parse(uri)
            _name.value = parsed.suggestedName
            _sourceLabel.value = parsed.format.name
            _state.value = ImportState.Ready(
                parsed.matches.mapIndexed { index, match ->
                    ImportRow(id = index, match = match, included = match.track != null)
                },
            )
        }
    }

    fun setName(value: String) {
        _name.value = value
    }

    fun toggleRow(id: Int) = updateRows { row ->
        if (row.id == id && row.isMatched) row.copy(included = !row.included) else row
    }

    fun setAllIncluded(included: Boolean) = updateRows { row ->
        if (row.isMatched) row.copy(included = included) else row
    }

    fun openPicker(id: Int) {
        _pickingFor.value = id
        val entry = rows().firstOrNull { it.id == id }?.match?.entry
        setPickerQuery(listOfNotNull(entry?.artist, entry?.title).joinToString(" "))
    }

    fun closePicker() {
        _pickingFor.value = null
        _pickerQuery.value = ""
    }

    fun setPickerQuery(query: String) {
        _pickerQuery.value = query
    }

    fun assign(id: Int, track: Track) {
        updateRows { row ->
            if (row.id == id) {
                row.copy(match = row.match.copy(track = track, confidence = MatchConfidence.HIGH), included = true)
            } else {
                row
            }
        }
        closePicker()
    }

    /** Creating and adding share it, so only one write of the import runs at a time. */
    private val submission = SingleSubmission()
    val submitting: StateFlow<Boolean> = submission.busy

    /** [fallbackName] is the localized "Playlist" the screen shows when the field is left empty. */
    fun createPlaylist(fallbackName: String) {
        val ids = selectedTrackIds()
        val playlistName = _name.value.trim().ifBlank { fallbackName }
        submission.launchIn(viewModelScope) {
            reporting("Creating a playlist") {
                _events.value = ImportEvent.Created(importService.createPlaylist(playlistName, ids))
            }
        }
    }

    fun addToExisting(playlistId: Long) {
        val ids = selectedTrackIds()
        submission.launchIn(viewModelScope) {
            reporting("Adding to playlist $playlistId") {
                importService.addToExisting(playlistId, ids)
                _events.value = ImportEvent.AddedToExisting(playlistId, ids.size)
            }
        }
    }

    fun exportUnmatched(uri: Uri) {
        val entries = rows().filterNot { it.isMatched }.map { it.match.entry }
        launchReporting("Exporting unmatched entries") {
            importService.exportUnmatched(uri, entries)
            _events.value = ImportEvent.UnmatchedExported
        }
    }

    fun consumeEvent() {
        _events.value = null
    }

    private fun selectedTrackIds(): List<Long> = rows().filter { it.included }.mapNotNull { it.track?.id }

    private fun rows(): List<ImportRow> = (_state.value as? ImportState.Ready)?.rows.orEmpty()

    private inline fun updateRows(crossinline transform: (ImportRow) -> ImportRow) {
        _state.update { current ->
            if (current !is ImportState.Ready) current else ImportState.Ready(current.rows.map { transform(it) })
        }
    }

    private fun launchReporting(
        what: String,
        onFailure: () -> Unit = { _events.value = ImportEvent.Error },
        block: suspend () -> Unit,
    ) = viewModelScope.launch { reporting(what, onFailure, block) }

    // File and database errors are shown to the user, not fatal.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun reporting(
        what: String,
        onFailure: () -> Unit = { _events.value = ImportEvent.Error },
        block: suspend () -> Unit,
    ) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KitsuLog.w(TAG, "$what failed", e)
            onFailure()
        }
    }

    private companion object {
        const val TAG = "PlaylistImport"
        const val STOP_TIMEOUT_MS = 5000L
        const val PICKER_LIMIT = 40
    }
}
