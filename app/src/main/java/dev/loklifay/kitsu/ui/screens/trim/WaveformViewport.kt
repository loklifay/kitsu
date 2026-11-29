package dev.loklifay.kitsu.ui.screens.trim

/** The visible stretch in milliseconds; stays within the track and never narrows below [MIN_SPAN_MS]. */
data class WaveformViewport(val startMs: Long, val spanMs: Long) {

    val endMs: Long get() = startMs + spanMs

    fun isZoomedIn(durationMs: Long): Boolean = spanMs < durationMs

    fun msAt(x: Float, width: Float): Long = startMs + (x / width * spanMs).toLong()

    fun xOf(ms: Long, width: Float): Float = (ms - startMs).toFloat() / spanMs * width

    /** Narrower by [factor] (wider below 1), keeping [focusMs] at the same screen position. */
    fun zoomed(factor: Float, focusMs: Long, durationMs: Long): WaveformViewport {
        val span = (spanMs / factor).toLong().coerceIn(minOf(MIN_SPAN_MS, durationMs), durationMs)
        val share = (focusMs - startMs).toFloat() / spanMs
        return WaveformViewport(focusMs - (span * share).toLong(), span).clamped(durationMs)
    }

    fun panned(deltaMs: Long, durationMs: Long): WaveformViewport =
        copy(startMs = startMs + deltaMs).clamped(durationMs)

    fun centredOn(ms: Long, durationMs: Long): WaveformViewport = copy(startMs = ms - spanMs / 2).clamped(durationMs)

    /** Moved just enough to bring [ms] into view. */
    fun following(ms: Long, durationMs: Long): WaveformViewport = when {
        ms < startMs -> copy(startMs = ms).clamped(durationMs)
        ms > endMs -> copy(startMs = ms - spanMs).clamped(durationMs)
        else -> this
    }

    fun clamped(durationMs: Long): WaveformViewport {
        val span = spanMs.coerceIn(1, durationMs.coerceAtLeast(1))
        return WaveformViewport(startMs.coerceIn(0, (durationMs - span).coerceAtLeast(0)), span)
    }

    companion object {
        const val MIN_SPAN_MS = 2_000L

        fun whole(durationMs: Long) = WaveformViewport(0, durationMs.coerceAtLeast(1))
    }
}
