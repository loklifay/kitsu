package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.service.loudness.LoudnessTagWorker
import dev.loklifay.kitsu.domain.service.loudness.LoudnessTagWrite
import dev.loklifay.kitsu.domain.service.loudness.LoudnessTagWriter
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** A request to write the measurement into some tracks' tags, from being worked out to being confirmed. */
sealed interface LoudnessTagRequest {
    data object Preparing : LoudnessTagRequest

    /** Nothing to write: no track was measured, or every one carries its measurement already. */
    data object Nothing : LoudnessTagRequest

    /**
     * [rewriteBytes] is the size of the files rewritten whole when it is worth saying; [replacing] counts
     * the tracks whose gains from another tool give way.
     */
    data class Ready(val tracks: Int, val replacing: Int, val rewriteBytes: Long?) : LoudnessTagRequest
}

sealed interface LoudnessTagEvent {
    data class NeedsPermission(val intentSender: IntentSender) : LoudnessTagEvent
    data object Started : LoudnessTagEvent

    /** The write could not be handed to the worker; nothing runs. */
    data object NotStarted : LoudnessTagEvent
}

/**
 * Works out what writing the measurement into the tags would change and asks for consent on Android 11+.
 * The write itself runs in [LoudnessTagWorker], which cannot show the consent dialog.
 */
@HiltViewModel
class LoudnessTagViewModel @Inject constructor(
    private val writer: LoudnessTagWriter,
    private val preferences: UserPreferencesRepository,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {

    private val _request = MutableStateFlow<LoudnessTagRequest?>(null)
    val request: StateFlow<LoudnessTagRequest?> = _request.asStateFlow()

    private val _events = MutableSharedFlow<LoudnessTagEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<LoudnessTagEvent> = _events.asSharedFlow()

    private var planned: List<LoudnessTagWrite> = emptyList()
    private var source = LoudnessSource.TAGS
    private var preparing: Job? = null
    private var pending: (suspend () -> Boolean)? = null

    /** [trackIds] null means the whole library. */
    fun prepare(trackIds: List<Long>?) {
        preparing?.cancel()
        _request.value = LoudnessTagRequest.Preparing
        preparing = viewModelScope.launch {
            source = preferences.playbackPreferences.first().loudnessSource
            planned = writer.plan(trackIds, source)
            _request.value = if (planned.isEmpty()) {
                LoudnessTagRequest.Nothing
            } else {
                LoudnessTagRequest.Ready(
                    tracks = planned.size,
                    replacing = planned.count { it.replacesForeignTags },
                    rewriteBytes = planned.map { it.target }
                        .filter { it.cueTrack == 0 || it.cueSheet == it.filePath }
                        .distinctBy { it.filePath }
                        .sumOf { it.fileSize }
                        .takeIf { it >= REWRITE_WARNING_BYTES },
                )
            }
        }
    }

    fun confirm() {
        val writes = planned.takeIf { it.isNotEmpty() } ?: return
        dismiss()
        viewModelScope.launch {
            val uris = writer.urisNeedingConsent(writes)
            pending = suspend { enqueue(writes) }
            if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                onConsent(granted = true)
            } else {
                val request = MediaStore.createWriteRequest(context.contentResolver, uris)
                _events.emit(LoudnessTagEvent.NeedsPermission(request.intentSender))
            }
        }
    }

    fun onConsent(granted: Boolean) {
        val enqueue = pending ?: return
        pending = null
        if (!granted) return
        viewModelScope.launch { _events.emit(if (enqueue()) LoudnessTagEvent.Started else LoudnessTagEvent.NotStarted) }
    }

    fun dismiss() {
        preparing?.cancel()
        _request.value = null
    }

    private suspend fun enqueue(writes: List<LoudnessTagWrite>) =
        LoudnessTagWorker.enqueue(context, writes.map { it.target.trackId }, source)
}
