package dev.loklifay.kitsu.service

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline

/** Timeline indices in playback order; with shuffle off that is the timeline itself. */
fun playbackOrder(timeline: Timeline, shuffled: Boolean): List<Int> {
    val order = ArrayList<Int>(timeline.windowCount)
    var index = timeline.getFirstWindowIndex(shuffled)
    while (index != C.INDEX_UNSET && order.size < timeline.windowCount) {
        order += index
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffled)
    }
    return order
}

/** Neighbours go in one call: every removal is a timeline change that the queue's listeners rewrite. */
fun Player.removeRuns(indices: List<Int>) {
    val descending = indices.distinct().sortedDescending()
    var runEnd = -1
    var runStart = -1
    for (index in descending) {
        when {
            runEnd < 0 -> {
                runEnd = index
                runStart = index
            }

            index == runStart - 1 -> runStart = index

            else -> {
                removeMediaItems(runStart, runEnd + 1)
                runEnd = index
                runStart = index
            }
        }
    }
    if (runEnd >= 0) removeMediaItems(runStart, runEnd + 1)
}
