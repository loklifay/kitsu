package dev.loklifay.kitsu.domain.service.trim

/** The trim editors' fine waveform: about one bar per 25 ms of a track [durationMs] long. */
fun trimDetailBars(durationMs: Long): Int =
    (durationMs / DETAIL_MS_PER_BAR).toInt().coerceIn(MIN_DETAIL_BARS, MAX_DETAIL_BARS)

private const val DETAIL_MS_PER_BAR = 25L
private const val MIN_DETAIL_BARS = 1_000
private const val MAX_DETAIL_BARS = 20_000
