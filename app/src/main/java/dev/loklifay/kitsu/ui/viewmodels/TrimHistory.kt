package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.service.trim.TrimMode

/** Everything an undo in the trim editor puts back. */
data class TrimSnapshot(
    val startMs: Long,
    val endMs: Long,
    val cuts: List<LongRange>,
    val selected: TrimHandle,
    val mode: TrimMode,
)

/** The trim editor's undo stack; changes under an open [group] join one entry until [close]. */
class TrimHistory(private val limit: Int = DEFAULT_LIMIT) {
    private val entries = ArrayDeque<TrimSnapshot>()
    private var openGroup: Any? = null

    val canUndo: Boolean get() = entries.isNotEmpty()

    /** Call with the state as it was before a change. */
    fun record(before: TrimSnapshot, group: Any? = null) {
        if (group != null && group == openGroup) return
        entries.addLast(before)
        if (entries.size > limit) entries.removeFirst()
        openGroup = group
    }

    fun close() {
        openGroup = null
    }

    fun undo(): TrimSnapshot? {
        openGroup = null
        return entries.removeLastOrNull()
    }

    fun clear() {
        entries.clear()
        openGroup = null
    }

    private companion object {
        const val DEFAULT_LIMIT = 100
    }
}
