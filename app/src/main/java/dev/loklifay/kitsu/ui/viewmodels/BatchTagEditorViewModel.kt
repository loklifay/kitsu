package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.BatchTagEditResult
import dev.loklifay.kitsu.domain.service.TagEditorService
import dev.loklifay.kitsu.domain.service.TrackMetadataUpdate
import dev.loklifay.kitsu.ui.ConsentKind
import dev.loklifay.kitsu.ui.MediaStoreConsent
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Runs one batch tag edit; on Android 11+ the files that need consent are asked for and the edit replayed. */
@HiltViewModel
class BatchTagEditorViewModel @Inject constructor(
    private val tagEditorService: TagEditorService,
    private val consent: MediaStoreConsent,
) : ViewModel() {

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    /** The outcome the sheet has not shown yet; held so a closed sheet does not miss it. */
    private val _result = MutableStateFlow<BatchTagEditResult.Applied?>(null)
    val result: StateFlow<BatchTagEditResult.Applied?> = _result.asStateFlow()

    fun apply(tracks: List<Track>, updates: TrackMetadataUpdate) {
        if (_running.value || tracks.isEmpty()) return
        _running.value = true
        val trackIds = tracks.map { it.id }
        viewModelScope.launch {
            val first = tagEditorService.batchUpdate(trackIds, updates)
            // A refusal of any batch drops the whole edit: nothing is replayed.
            val outcome = when {
                first !is BatchTagEditResult.NeedsConsent -> first
                consent.ask(ConsentKind.WRITE, first.uris).allGranted -> tagEditorService.batchUpdate(trackIds, updates)
                else -> null
            }
            _result.value = when (outcome) {
                is BatchTagEditResult.Applied -> outcome

                is BatchTagEditResult.NeedsConsent -> {
                    KitsuLog.w(TAG, "${outcome.uris.size} files still refused the write after consent")
                    BatchTagEditResult.Applied(succeeded = 0, total = trackIds.size)
                }

                null -> null
            }
            _running.value = false
        }
    }

    fun consumeResult() {
        _result.value = null
    }

    private companion object {
        const val TAG = "BatchTagEditor"
    }
}
