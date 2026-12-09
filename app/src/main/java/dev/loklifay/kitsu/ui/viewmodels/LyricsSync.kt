package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.service.LyricsLine
import dev.loklifay.kitsu.domain.service.isTimed
import dev.loklifay.kitsu.domain.service.movedBy
import dev.loklifay.kitsu.domain.service.shiftedEarlier
import dev.loklifay.kitsu.domain.service.syncedUpTo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Where a tap sync stands: the line under the pointer, the lines tapped so far, and whether the text
 * was already synced, which lets a sync stop early and fix only some lines.
 */
data class SyncProgress(val lineIndex: Int = 0, val tapped: Set<Int> = emptySet(), val wasTimed: Boolean = false) {
    val canFinishEarly: Boolean get() = wasTimed && tapped.isNotEmpty()
}

/**
 * Tap sync on the lines [LyricsViewModel] shows; the offset is folded in at the start so every time is an audio time.
 * A sync ended early keeps the untapped lines after the last tapped one. [finish] also learns if every line was tapped.
 * While another track plays ([playsSyncedTrack] is false) taps, steps and seeks do nothing.
 */
class LyricsSync(
    private val lines: MutableStateFlow<List<LyricsLine>>,
    private val livePositionMs: () -> Long,
    private val seekTo: (Long) -> Unit,
    private val playsSyncedTrack: () -> Boolean,
    private val finish: (lines: List<LyricsLine>, complete: Boolean) -> Unit,
) {

    private val _progress = MutableStateFlow(SyncProgress())
    val progress: StateFlow<SyncProgress> = _progress.asStateFlow()

    /** Restored when the sync is abandoned. */
    private var before: List<LyricsLine>? = null

    /** The lines in audio time as the sync began; what untapped lines are carried from. */
    private var start: List<LyricsLine> = emptyList()

    val hasTaps: Boolean get() = _progress.value.tapped.isNotEmpty()

    fun begin(offsetMs: Long) {
        val current = lines.value
        before = current
        start = current.map { it.shiftedEarlier(offsetMs) }
        lines.value = start
        _progress.value = SyncProgress(wasTimed = current.isTimed())
    }

    fun abandon() {
        before?.let { lines.value = it }
        end()
    }

    /** Stamps the line under the pointer with the playback position at the tap. */
    fun tap() {
        if (!playsSyncedTrack()) return
        val index = _progress.value.lineIndex
        val current = lines.value.toMutableList()
        val line = current.getOrNull(index) ?: return
        // The words move with their line so the karaoke fill keeps matching.
        current[index] = line.movedBy(livePositionMs() - line.timestampMs)
        lines.value = current
        val progress = _progress.value.let { it.copy(lineIndex = index + 1, tapped = it.tapped + index) }
        val untapped = current.indices.firstOrNull { it !in progress.tapped }
        _progress.value = progress
        when {
            untapped == null || (progress.lineIndex >= current.size && progress.wasTimed) -> complete()

            // In a text that had no times, an untapped line past the end would stay at zero.
            progress.lineIndex >= current.size -> _progress.value = progress.copy(lineIndex = untapped)
        }
    }

    fun lineBack() {
        if (!playsSyncedTrack()) return
        _progress.update { it.copy(lineIndex = (it.lineIndex - 1).coerceAtLeast(0)) }
    }

    /** Rewinds playback a little, for a line that went by before the tap. */
    fun rewind() {
        if (!playsSyncedTrack()) return
        seekTo((livePositionMs() - REWIND_MS).coerceAtLeast(0L))
    }

    /** Puts the pointer on [index] and, where the line has a time, plays from a little before it. */
    fun pick(index: Int) {
        if (!playsSyncedTrack()) return
        val line = lines.value.getOrNull(index) ?: return
        _progress.update { it.copy(lineIndex = index) }
        leadInTo(line)?.let(seekTo)
    }

    /** Where playback picks up for the line under the pointer, as [pick] would play it, or the track's start. */
    fun resumePositionMs(): Long {
        val current = lines.value
        val line = current.getOrNull(_progress.value.lineIndex.coerceAtMost(current.lastIndex)) ?: return 0L
        return leadInTo(line) ?: 0L
    }

    private fun leadInTo(line: LyricsLine): Long? =
        line.timestampMs.takeIf { it > 0L }?.let { (it - LEAD_IN_MS).coerceAtLeast(0L) }

    /** Keeps the taps made so far; only a text that was synced before can stop short of its end. */
    fun finishEarly() {
        if (_progress.value.canFinishEarly) complete()
    }

    private fun complete() {
        val tapped = _progress.value.tapped
        val result = lines.value.syncedUpTo(tapped.max(), start)
        val everyLine = tapped.size == result.size
        end()
        finish(result, everyLine)
    }

    private fun end() {
        before = null
        start = emptyList()
        _progress.value = SyncProgress()
    }

    private companion object {
        const val REWIND_MS = 2_000L
        const val LEAD_IN_MS = 3_000L
    }
}
