package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.domain.model.QueueSequence

/** A row put at [rowIndex] in place of a source list's lost ones, so that playback continues into the list. */
internal class QueueAnchor(val rowIndex: Int, val trackId: Long, val place: QueuePlaceExport, val window: SourceWindow)

/**
 * An anchor for each source list whose rows were all lost.
 * [kept] tells which rows are left; [lists] are the source lists by local id.
 */
internal fun QueueExport.lostListAnchors(kept: List<Boolean>, lists: List<LongArray>): List<QueueAnchor> =
    places.withIndex()
        .mapNotNull { (row, place) -> place?.let { row to it } }
        .groupBy { (_, place) -> place.list }
        .filterValues { rows -> rows.none { (row, _) -> kept.getOrElse(row) { false } } }
        .mapNotNull { (list, rows) ->
            val ids = lists.getOrNull(list) ?: return@mapNotNull null
            val (row, _) = rows.firstOrNull { it.first >= currentIndex } ?: rows.last()
            sourceLists[list].anchorAt(row, list, ids, lastPosition = rows.last().second.position)
        }

/** The nearest available track after the list's window, else before it. */
private fun SourceListExport.anchorAt(rowIndex: Int, list: Int, ids: LongArray, lastPosition: Int): QueueAnchor? {
    if (lastPosition !in ids.indices) return null
    val sequence = QueueSequence(ids, seed)
    val cyclic = remaining < 0
    val steps = if (cyclic) {
        val next = sequence.stepOf(lastPosition) + 1
        (next until next + ids.size).asSequence()
    } else {
        ((ids.size - remaining).coerceAtLeast(0) until ids.size).asSequence() +
            (minOf(earlier, ids.size) - 1 downTo 0).asSequence()
    }
    val step = steps.map { it.mod(ids.size) }.firstOrNull { ids[sequence.positionAt(it)] != 0L } ?: return null
    val position = sequence.positionAt(step)
    val window = if (cyclic) SourceWindow(-1, -1) else SourceWindow(remaining = ids.size - step - 1, earlier = step)
    return QueueAnchor(rowIndex, ids[position], QueuePlaceExport(list, position), window)
}
