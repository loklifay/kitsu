package dev.loklifay.kitsu.domain.service.trim

/**
 * A stretch of the source kept, in microseconds; [OPEN_END] as [endUs] means "to the last frame" (stored durations run
 * short).
 */
data class KeptSpan(val startUs: Long, val endUs: Long) {
    val durationUs: Long get() = endUs - startUs
}

/**
 * What a trim keeps: one range of the track with, optionally, pieces cut out of its middle. The
 * spans are sorted, non-empty and never overlap, whatever the editor handed in.
 */
class TrimPlan private constructor(val spans: List<KeptSpan>) {

    /** Meaningful only for a plan that stops before the source's end. */
    val durationUs: Long get() = spans.sumOf { it.durationUs }

    val isEmpty: Boolean get() = spans.isEmpty()

    fun keepsAllOf(sourceDurationUs: Long): Boolean =
        spans.size == 1 && spans[0].startUs <= 0 && spans[0].endUs >= sourceDurationUs

    /** Each kept span as a plan of its own: the pieces a split saves as separate files. */
    fun pieces(): List<TrimPlan> = spans.map { TrimPlan(listOf(it)) }

    /** Where a moment of the source lands in the output, or null when it was cut away. */
    fun mapPosition(sourceUs: Long): Long? {
        var before = 0L
        for (span in spans) {
            if (sourceUs < span.startUs) return null
            if (sourceUs < span.endUs) return before + (sourceUs - span.startUs)
            before += span.durationUs
        }
        return null
    }

    /** What is left of [startUs]..[endUs] in the output, or null when all of it is cut away. */
    fun mapSpan(startUs: Long, endUs: Long): LongRange? {
        var before = 0L
        var first: Long? = null
        var last = 0L
        for (span in spans) {
            val from = maxOf(startUs, span.startUs)
            val to = minOf(endUs, span.endUs)
            if (from < to) {
                if (first == null) first = before + (from - span.startUs)
                last = before + (to - span.startUs)
            }
            before += span.durationUs
        }
        return first?.let { it..last }
    }

    companion object {
        /** Keeps [startUs]..[endUs] of a source [sourceDurationUs] long, minus [cuts], all clamped to the source. */
        fun of(sourceDurationUs: Long, startUs: Long, endUs: Long, cuts: List<LongRange> = emptyList()): TrimPlan {
            val start = startUs.coerceIn(0, sourceDurationUs)
            val end = if (endUs >= sourceDurationUs) OPEN_END else endUs.coerceAtLeast(start)
            var spans = listOf(KeptSpan(start, end))
            for (cut in cuts.sortedBy { it.first }) {
                val cutEnd = if (cut.last >= sourceDurationUs) OPEN_END else cut.last
                spans = spans.flatMap { span -> span.minus(cut.first, cutEnd) }
            }
            return TrimPlan(spans.filter { it.durationUs > 0 })
        }

        /** [of] for an editor that works in milliseconds of the source. */
        fun ofMillis(
            sourceDurationMs: Long,
            startMs: Long,
            endMs: Long,
            cuts: List<LongRange> = emptyList(),
        ): TrimPlan = of(
            sourceDurationUs = sourceDurationMs * MICROS_PER_MILLI,
            startUs = startMs * MICROS_PER_MILLI,
            endUs = endMs * MICROS_PER_MILLI,
            cuts = cuts.map { it.first * MICROS_PER_MILLI..it.last * MICROS_PER_MILLI },
        )

        /** The batch form: [headUs] off the start and [tailUs] off the end. */
        fun edges(sourceDurationUs: Long, headUs: Long, tailUs: Long): TrimPlan =
            of(sourceDurationUs, startUs = headUs, endUs = sourceDurationUs - tailUs)

        const val OPEN_END = Long.MAX_VALUE
        const val MICROS_PER_MILLI = 1_000L

        private fun KeptSpan.minus(cutStart: Long, cutEnd: Long): List<KeptSpan> = when {
            cutEnd <= startUs || cutStart >= endUs -> listOf(this)

            else -> listOfNotNull(
                KeptSpan(startUs, cutStart).takeIf { cutStart > startUs },
                KeptSpan(cutEnd, endUs).takeIf { cutEnd < endUs },
            )
        }
    }
}
