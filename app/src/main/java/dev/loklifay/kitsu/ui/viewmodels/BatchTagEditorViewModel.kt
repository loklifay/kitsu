package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.BatchTagEditResult
import dev.loklifay.kitsu.domain.service.TagEditorService
import dev.loklifay.kitsu.domain.service.TrackMetadataUpdate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Runs one batch tag edit; on Android 11+ a consent refusal is handed up once for the batch and the edit replayed. */
@HiltViewModel
class BatchTagEditorViewModel @Inject constructor(private val tagEditorService: TagEditorService) : ViewModel() {

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    /** The outcome the sheet has not shown yet; held so a closed sheet does not miss it. */
    private val _result = MutableStateFlow<BatchTagEditResult?>(null)
    val result: StateFlow<BatchTagEditResult?> = _result.asStateFlow()

    private var pending: Pair<List<Track>, TrackMetadataUpdate>? = null

    fun apply(tracks: List<Track>, updates: TrackMetadataUpdate) {
        if (_running.value || tracks.isEmpty()) return
        pending = tracks to updates
        run()
    }

    fun onConsent(granted: Boolean) {
        if (granted) {
            run()
        } else {
            pending = null
            _running.value = false
        }
    }

    fun consumeResult() {
        _result.value = null
    }

    private fun run() {
        val (tracks, updates) = pending ?: return
        _running.value = true
        viewModelScope.launch {
            val outcome = tagEditorService.batchUpdate(tracks.map { it.id }, updates)
            if (outcome is BatchTagEditResult.Applied) {
                pending = null
                _running.value = false
            }
            _result.value = outcome
        }
    }
}
