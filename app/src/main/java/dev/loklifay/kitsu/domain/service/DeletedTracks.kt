package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Tracks whose files and rows are gone, one set per request. The loaded queue may still hold them. */
@Singleton
class DeletedTracks @Inject constructor() {

    private val _events = MutableSharedFlow<Set<Long>>(extraBufferCapacity = BUFFER)
    val events: SharedFlow<Set<Long>> = _events.asSharedFlow()

    fun announce(trackIds: Set<Long>) {
        if (trackIds.isEmpty()) return
        if (!_events.tryEmit(trackIds)) {
            KitsuLog.w(TAG, "A delete of ${trackIds.size} tracks was not announced", category = ErrorCategory.PLAYBACK)
        }
    }

    private companion object {
        const val TAG = "DeletedTracks"
        const val BUFFER = 16
    }
}
