package dev.loklifay.kitsu.domain.service

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App-scoped progress of the library-wide passes (`LibraryFetchPassWorker`, `DecodePassWorker`,
 * `LoudnessTagWorker`); the workers update it, the settings screens observe it.
 */
@Singleton
class LibraryPassProgress @Inject constructor() {

    enum class Kind { ALBUMS, ARTISTS, LYRICS, WAVEFORMS, LOUDNESS, LOUDNESS_TAGS, EXTENDED_TAGS }

    data class State(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val found: Int = 0)

    /** A pass that went through its whole list, as opposed to one that was stopped. */
    data class Completion(val kind: Kind, val found: Int)

    private val states = Kind.entries.associateWith { MutableStateFlow(State()) }

    private val _completions = MutableSharedFlow<Completion>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val completions: SharedFlow<Completion> = _completions.asSharedFlow()

    fun state(kind: Kind): StateFlow<State> = states.getValue(kind).asStateFlow()

    fun start(kind: Kind, total: Int) {
        states.getValue(kind).value = State(running = true, total = total)
    }

    fun update(kind: Kind, done: Int, found: Int) {
        val flow = states.getValue(kind)
        flow.value = flow.value.copy(done = done, found = found)
    }

    fun complete(kind: Kind, found: Int) {
        _completions.tryEmit(Completion(kind, found))
    }

    fun finish(kind: Kind) {
        states.getValue(kind).value = State()
    }
}
