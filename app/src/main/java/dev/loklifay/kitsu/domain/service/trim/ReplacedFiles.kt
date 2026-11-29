package dev.loklifay.kitsu.domain.service.trim

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Trims that rewrote a library file in place; id and path stay, so queue and waveform holders must listen here. */
@Singleton
class ReplacedFiles @Inject constructor() {

    private val _events = MutableSharedFlow<ReplacedFile>(extraBufferCapacity = BUFFER)
    val events: SharedFlow<ReplacedFile> = _events.asSharedFlow()

    fun announce(file: ReplacedFile) {
        _events.tryEmit(file)
    }

    private companion object {
        const val BUFFER = 16
    }
}

/** [plan] maps a moment of the old file to the new one. */
data class ReplacedFile(val trackId: Long, val plan: TrimPlan)
