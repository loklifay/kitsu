package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.isInsideFolder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Library files moved or renamed after their rows followed; loaded queue items still name the old path. */
@Singleton
class RelocatedFiles @Inject constructor() {

    private val _events = MutableSharedFlow<Relocation>(extraBufferCapacity = BUFFER)
    val events: SharedFlow<Relocation> = _events.asSharedFlow()

    fun announce(relocation: Relocation) {
        if (!_events.tryEmit(relocation)) {
            KitsuLog.w(TAG, "A file relocation was not announced: $relocation", category = ErrorCategory.PLAYBACK)
        }
    }

    private companion object {
        const val TAG = "RelocatedFiles"
        const val BUFFER = 16
    }
}

/** One per request: a folder is named by its old and new path, never by its thousands of rows. */
sealed interface Relocation {
    fun covers(trackId: Long?, filePath: String?): Boolean

    data class Tracks(val trackIds: Set<Long>) : Relocation {
        override fun covers(trackId: Long?, filePath: String?) = trackId in trackIds
    }

    data class Folder(val from: String, val to: String) : Relocation {
        override fun covers(trackId: Long?, filePath: String?) = filePath != null && isInsideFolder(filePath, from)
    }
}
