package dev.loklifay.kitsu.domain.service

/** The line and its words, [deltaMs] later (earlier when negative); nothing moves before the start. */
fun LyricsLine.movedBy(deltaMs: Long): LyricsLine = if (deltaMs == 0L) {
    this
} else {
    copy(
        timestampMs = (timestampMs + deltaMs).coerceAtLeast(0L),
        words = words?.map { it.copy(timestampMs = (it.timestampMs + deltaMs).coerceAtLeast(0L)) },
    )
}

/**
 * The line at [index] moved to [atMs], never onto or past its neighbours as LRC stores them; it stays put when
 * there is no room. [fromHere] takes every later line along by the same amount.
 */
fun List<LyricsLine>.retimed(index: Int, atMs: Long, fromHere: Boolean): List<LyricsLine> {
    val line = getOrNull(index) ?: return this
    val floor = getOrNull(index - 1)?.timestampMs?.let(::earliestAfter) ?: 0L
    val ceiling = if (fromHere) Long.MAX_VALUE else getOrNull(index + 1)?.timestampMs?.let(::latestBefore)
    if (ceiling != null && ceiling < floor) return this
    val deltaMs = atMs.coerceIn(floor, ceiling ?: Long.MAX_VALUE) - line.timestampMs
    return mapIndexed { i, other ->
        when {
            i == index -> other.movedBy(deltaMs)
            fromHere && i > index -> other.movedBy(deltaMs)
            else -> other
        }
    }
}

/**
 * The lines as they fall in a trimmed file. [mapAudioMs] maps old audio time to new, null for a cut
 * moment (the line goes). Times move as heard, so a line shown [offsetMs] early stays that early.
 */
fun List<LyricsLine>.carriedThrough(offsetMs: Long, mapAudioMs: (Long) -> Long?): List<LyricsLine> =
    mapNotNull { line ->
        val heardMs = (line.timestampMs - offsetMs).coerceAtLeast(0L)
        val mappedMs = mapAudioMs(heardMs) ?: return@mapNotNull null
        val deltaMs = mappedMs - heardMs
        line.copy(
            timestampMs = (line.timestampMs + deltaMs).coerceAtLeast(0L),
            words = line.words?.map { word ->
                val wordHeardMs = (word.timestampMs - offsetMs).coerceAtLeast(0L)
                val wordDeltaMs = mapAudioMs(wordHeardMs)?.minus(wordHeardMs) ?: deltaMs
                word.copy(timestampMs = (word.timestampMs + wordDeltaMs).coerceAtLeast(0L))
            },
        )
    }

/**
 * A tap sync ended at [lastTapped]: later lines follow it by the same amount,
 * and every line starts after the one above it as LRC stores them.
 */
fun List<LyricsLine>.syncedUpTo(lastTapped: Int, original: List<LyricsLine>): List<LyricsLine> {
    val deltaMs = (getOrNull(lastTapped)?.timestampMs ?: return this) - original[lastTapped].timestampMs
    var floorMs = 0L
    return mapIndexed { index, line ->
        val placed = if (index > lastTapped) original[index].movedBy(deltaMs) else line
        val kept = if (placed.timestampMs < floorMs) placed.movedBy(floorMs - placed.timestampMs) else placed
        floorMs = earliestAfter(kept.timestampMs)
        kept
    }
}

/** Lines at zero stay apart when read back, so only a timed line takes up its hundredth. */
private fun earliestAfter(timestampMs: Long): Long =
    if (timestampMs == 0L) 0L else timestampMs - timestampMs % LRC_STEP_MS + LRC_STEP_MS

private fun latestBefore(timestampMs: Long): Long = timestampMs - timestampMs % LRC_STEP_MS - 1
