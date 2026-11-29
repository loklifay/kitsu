package dev.loklifay.kitsu.domain.service.trim

/**
 * A trim output's waveform cut from the source's [peaks] so no decode is needed: [barCount] bars over what [plan]
 * keeps, renormalised to the loudest bar because the loudest moment may have been cut away.
 */
fun trimmedWaveform(peaks: FloatArray, sourceDurationUs: Long, plan: TrimPlan, barCount: Int): FloatArray? {
    if (peaks.isEmpty() || sourceDurationUs <= 0 || barCount <= 0) return null
    val spans = plan.spans
        .map { KeptSpan(it.startUs, it.endUs.coerceAtMost(sourceDurationUs)) }
        .filter { it.durationUs > 0 }
    val outputUs = spans.sumOf { it.durationUs }
    if (outputUs <= 0) return null

    fun sourceAt(outputPositionUs: Long): Long {
        var before = 0L
        for (span in spans) {
            if (outputPositionUs < before + span.durationUs) return span.startUs + (outputPositionUs - before)
            before += span.durationUs
        }
        return spans.last().endUs - 1
    }

    fun peakAt(outputPositionUs: Long): Float =
        peaks[(sourceAt(outputPositionUs) * peaks.size / sourceDurationUs).toInt().coerceIn(0, peaks.lastIndex)]

    val peakUs = (sourceDurationUs / peaks.size).coerceAtLeast(1)
    val bars = FloatArray(barCount) { bar ->
        val from = outputUs * bar / barCount
        val last = (outputUs * (bar + 1) / barCount - 1).coerceAtLeast(from)
        var level = peakAt(last)
        var at = from
        while (at < last) {
            level = maxOf(level, peakAt(at))
            at += peakUs
        }
        level
    }
    val loudest = bars.max()
    return if (loudest > 0f) FloatArray(barCount) { bars[it] / loudest } else bars
}
