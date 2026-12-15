package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.ownsFile
import dev.loklifay.kitsu.domain.service.CheckedCopies
import dev.loklifay.kitsu.domain.service.DeleteJournal
import dev.loklifay.kitsu.domain.service.TrackDeletion
import dev.loklifay.kitsu.ui.ConsentKind
import dev.loklifay.kitsu.ui.MediaStoreConsent
import dev.loklifay.kitsu.util.SharedStorage
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface TrackDeleteEvent {
    data object CueTracksKept : TrackDeleteEvent
    data class Deleted(val count: Int) : TrackDeleteEvent
    data object Failed : TrackDeleteEvent

    /** A later consent was refused: the batches agreed to before it are gone, the rest stays. */
    data class Partly(val deleted: Int, val total: Int) : TrackDeleteEvent

    /** A file the delete was checked against changed before a consent was asked; [count] tracks stay. */
    data class ChangedKept(val count: Int) : TrackDeleteEvent
}

/** Files to delete that no system dialog covers, waiting for Kitsu's own confirmation. */
class PendingDirectDelete(val tracks: List<Track>, val checked: CheckedCopies)

/**
 * Deletes tracks' files for the whole activity, so a consent answered after a recreation still lands.
 * Without a system dialog to ask, the caller has confirmed first; see [SharedStorage.deletesDirectly].
 */
@HiltViewModel
class TrackDeleteViewModel @Inject constructor(
    private val trackDeletion: TrackDeletion,
    private val deleteJournal: DeleteJournal,
    private val consent: MediaStoreConsent,
    private val storage: SharedStorage,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _events = MutableSharedFlow<TrackDeleteEvent>(extraBufferCapacity = EVENT_BUFFER)
    val events: SharedFlow<TrackDeleteEvent> = _events.asSharedFlow()

    private val _confirming = MutableStateFlow<PendingDirectDelete?>(null)
    val confirming: StateFlow<PendingDirectDelete?> = _confirming.asStateFlow()

    val confirmsInApp: Boolean get() = storage.deletesDirectly()

    fun delete(requested: List<Track>, checked: CheckedCopies) {
        // A cue track's file is the whole image: deleting it would take every other track along.
        val (tracks, cueTracks) = requested.partition { it.ownsFile }
        if (cueTracks.isNotEmpty()) _events.tryEmit(TrackDeleteEvent.CueTracksKept)
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            if (storage.deletesDirectly()) {
                deleteDirectly(tracks, checked)
                return@launch
            }
            val storeUris = withContext(ioDispatcher) {
                tracks.mapNotNull { track -> storage.audioContentUriOf(track.filePath)?.let { it to track } }.toMap()
            }
            val inStore = storeUris.values.mapTo(HashSet()) { it.id }
            val direct = tracks.filter { it.id !in inStore }
            if (storeUris.isEmpty()) {
                _confirming.value = PendingDirectDelete(direct, checked)
            } else {
                deleteWithConsent(storeUris, direct, checked)
            }
        }
    }

    fun confirm() {
        val pending = _confirming.value ?: return
        _confirming.value = null
        viewModelScope.launch { deleteDirectly(pending.tracks, pending.checked) }
    }

    fun dismissConfirmation() {
        _confirming.value = null
    }

    /**
     * The system deletes each batch at once, so the checked groups are compared again before each dialog.
     * Files that need no dialog go only after every batch was agreed to.
     */
    private suspend fun deleteWithConsent(storeUris: Map<Uri, Track>, direct: List<Track>, checked: CheckedCopies) {
        val total = storeUris.size + direct.size
        var changed = false
        val journalled = mutableListOf<String>()
        val agreed = mutableListOf<Long>()
        val outcome = consent.ask(ConsentKind.DELETE, storeUris.keys) { batch ->
            withContext(ioDispatcher) {
                val doomed = batch.pathsIn(storeUris)
                // The next batch is requested only after this one was agreed to.
                checked.dropGone(agreed)
                checked.stillHold(doomed.keys).also { asChecked ->
                    changed = !asChecked
                    if (asChecked) {
                        agreed += doomed.keys
                        deleteJournal.record(doomed)?.let(journalled::add)
                    }
                }
            }
        }
        val approved = outcome.granted.flatten().map(storeUris::getValue)
        if (approved.isNotEmpty()) {
            withContext(ioDispatcher) {
                trackDeletion.forgetDeleted(approved.associate { it.id to it.filePath })
                checked.dropGone(approved.map { it.id })
            }
        }
        withContext(ioDispatcher) { deleteJournal.clear(journalled) }
        if (changed) _events.emit(TrackDeleteEvent.ChangedKept(storeUris.size - approved.size))
        if (outcome.refused) {
            if (approved.isNotEmpty()) _events.emit(TrackDeleteEvent.Partly(approved.size, total))
            return
        }
        val deleted = if (direct.isEmpty()) emptySet() else deleteHeld(direct, checked)
        val allGone = deleted.size == direct.size
        _events.emit(if (allGone) TrackDeleteEvent.Deleted(approved.size + deleted.size) else TrackDeleteEvent.Failed)
    }

    private suspend fun deleteDirectly(tracks: List<Track>, checked: CheckedCopies) {
        // Only a file that is gone takes its row along: a kept file keeps its favourite and playlists.
        val deleted = deleteHeld(tracks, checked)
        _events.emit(
            if (deleted.size ==
                tracks.size
            ) {
                TrackDeleteEvent.Deleted(deleted.size)
            } else {
                TrackDeleteEvent.Failed
            },
        )
    }

    private suspend fun deleteHeld(tracks: List<Track>, checked: CheckedCopies): Set<Long> =
        withContext(ioDispatcher) { trackDeletion.delete(tracks.map { it.id }, checked) }

    private fun List<Uri>.pathsIn(storeUris: Map<Uri, Track>): Map<Long, String> =
        associate { uri -> storeUris.getValue(uri).let { it.id to it.filePath } }

    private companion object {
        const val EVENT_BUFFER = 4
    }
}
