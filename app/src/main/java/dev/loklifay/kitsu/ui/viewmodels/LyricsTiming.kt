package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.domain.service.LyricsLine
import dev.loklifay.kitsu.domain.service.isTimed
import dev.loklifay.kitsu.domain.service.retimed
import dev.loklifay.kitsu.service.PlaybackManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How far a long press on a line reaches. */
enum class RetimeScope { WHOLE_TEXT, FROM_HERE, ONLY_LINE }

/** A line held by a long press, and where playback was at that moment. */
data class HeldLine(val index: Int, val line: LyricsLine, val positionMs: Long)

/**
 * How the shown lyrics line up with the audio. The track's offset moves the clock (positive shows lines sooner),
 * never the lines; a held line moves itself and the result becomes the user's own version through [commit].
 */
class LyricsTiming(
    private val scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher,
    private val offsets: LyricsOffsetDao,
    private val playbackManager: PlaybackManager,
    private val lines: StateFlow<List<LyricsLine>>,
    private val trackId: () -> Long?,
    private val snapshot: () -> LyricsSnapshot,
    private val commit: (List<LyricsLine>) -> Unit,
    private val events: MutableSharedFlow<LyricsEvent>,
) {

    private val _offsetMs = MutableStateFlow(0L)
    val offsetMs: StateFlow<Long> = _offsetMs.asStateFlow()

    private val _held = MutableStateFlow<HeldLine?>(null)
    val held: StateFlow<HeldLine?> = _held.asStateFlow()

    /** One writer, so offsets reach the database in the order they were set. */
    private val offsetWrites = Channel<OffsetWrite>(Channel.UNLIMITED)

    init {
        scope.launch(ioDispatcher) {
            for (write in offsetWrites) {
                when (write) {
                    is OffsetWrite.Set -> if (write.offsetMs == 0L) {
                        offsets.clear(write.trackId)
                    } else {
                        offsets.save(write.trackId, write.offsetMs)
                    }

                    is OffsetWrite.ClearIf -> offsets.clearIf(write.trackId, write.offsetMs)
                }
            }
        }
    }

    /** A new track starts unmoved until its stored offset is read. */
    fun forget() {
        _offsetMs.value = 0L
        _held.value = null
    }

    /** Applied only while [trackId] is still the loaded track. */
    suspend fun load(trackId: Long) {
        val stored = offsets.offsetOf(trackId) ?: 0L
        if (trackId() == trackId) _offsetMs.value = stored
    }

    /** Stored for the track and applied the next time it plays. */
    fun setOffset(offsetMs: Long) {
        setOffsetFor(trackId() ?: return, offsetMs)
    }

    /** For a change that finishes after a skip: [trackId] keeps it, and the shown clock only if it is still loaded. */
    fun setOffsetFor(trackId: Long, offsetMs: Long) {
        if (trackId() == trackId) _offsetMs.value = offsetMs
        offsetWrites.trySend(OffsetWrite.Set(trackId, offsetMs))
    }

    /** Drops [trackId]'s offset only while it is still [offsetMs]: one set since stays. */
    fun clearOffsetIf(trackId: Long, offsetMs: Long) {
        if (offsetMs == 0L) return
        if (trackId() == trackId && _offsetMs.value == offsetMs) _offsetMs.value = 0L
        offsetWrites.trySend(OffsetWrite.ClearIf(trackId, offsetMs))
    }

    fun nudgeOffset(deltaMs: Long) = setOffset(_offsetMs.value + deltaMs)

    fun seekTarget(line: LyricsLine): Long = (line.timestampMs - _offsetMs.value).coerceAtLeast(0L)

    /** Asked of the controller, not the last tick: the tick can be a quarter of a second old. */
    fun livePositionMs(): Long = playbackManager.livePosition()?.positionMs ?: playbackManager.positionMs.value

    /** Marks the line at [index] as sung now; [retimeHeld] applies it. */
    fun hold(index: Int) {
        val current = lines.value
        val line = current.getOrNull(index)?.takeIf { current.isTimed() } ?: return
        _held.value = HeldLine(index, line, livePositionMs())
    }

    fun release() {
        _held.value = null
    }

    /**
     * The held line made current at the moment it was held: by moving the whole text through the
     * offset, or by moving the line, alone or with everything after it.
     */
    fun retimeHeld(scope: RetimeScope) {
        val held = heldInPlace() ?: return
        _held.value = null
        val before = snapshot()
        val change = when (scope) {
            RetimeScope.WHOLE_TEXT -> {
                setOffset(held.line.timestampMs - held.positionMs)
                LyricsChange.Offset(_offsetMs.value)
            }

            RetimeScope.FROM_HERE, RetimeScope.ONLY_LINE -> {
                val atMs = held.positionMs + _offsetMs.value
                commit(lines.value.retimed(held.index, atMs, fromHere = scope == RetimeScope.FROM_HERE))
                LyricsChange.LinesRetimed
            }
        }
        this.scope.launch { events.emit(LyricsEvent.Undoable(change, before)) }
    }

    /** Moves the held line alone by [deltaMs] and keeps it held, for steps by ear. */
    fun nudgeHeld(deltaMs: Long) {
        val held = heldInPlace() ?: return
        val moved = lines.value.retimed(held.index, held.line.timestampMs + deltaMs, fromHere = false)
        commit(moved)
        _held.update { it?.copy(line = moved[held.index]) }
    }

    /** The held line while it is still in place in the text; null after the text changed. */
    private fun heldInPlace(): HeldLine? {
        val held = _held.value ?: return null
        if (lines.value.getOrNull(held.index) == held.line) return held
        release()
        return null
    }
}

private sealed interface OffsetWrite {
    data class Set(val trackId: Long, val offsetMs: Long) : OffsetWrite
    data class ClearIf(val trackId: Long, val offsetMs: Long) : OffsetWrite
}
