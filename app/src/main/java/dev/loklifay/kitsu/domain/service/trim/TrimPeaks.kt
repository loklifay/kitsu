package dev.loklifay.kitsu.domain.service.trim

/**
 * What the editor reads off a track's waveform: where near a dragged edge it is quiet enough to cut
 * without a click. [peaks] are levels 0..1 spread evenly over [durationMs].
 */
class TrimPeaks(private val peaks: FloatArray, private val durationMs: Long) {

    /**
     * The quiet moment nearest to [positionMs] within [windowMs] either side, or null when the music
     * does not pause there: an edge dropped into sound stays exactly where it was put.
     */
    fun quietNear(positionMs: Long, windowMs: Long = SNAP_WINDOW_MS, threshold: Float = SILENCE_LEVEL): Long? {
        if (peaks.isEmpty() || durationMs <= 0) return null
        val centre = indexOf(positionMs)
        val reach = (windowMs * peaks.size / durationMs).toInt().coerceAtLeast(1)
        return (0..reach).asSequence()
            .flatMap { offset -> sequenceOf(centre - offset, centre + offset) }
            .firstOrNull { it in peaks.indices && peaks[it] <= threshold }
            ?.let { index -> msOf(index) + (msOf(index + 1) - msOf(index)) / 2 }
    }

    private fun indexOf(ms: Long): Int = (ms * peaks.size / durationMs).toInt().coerceIn(0, peaks.lastIndex)

    private fun msOf(index: Int): Long = index.toLong() * durationMs / peaks.size

    companion object {
        /** A level this low, on a waveform normalised to its loudest moment, is heard as silence. */
        const val SILENCE_LEVEL = 0.04f
        const val SNAP_WINDOW_MS = 300L
    }
}
