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
 * The line at [index] moved to [atMs], never past its neighbours; [fromHere] takes every later line along
 * by the same amount.
 */
fun List<LyricsLine>.retimed(index: Int, atMs: Long, fromHere: Boolean): List<LyricsLine> {
    val line = getOrNull(index) ?: return this
    val floor = getOrNull(index - 1)?.timestampMs ?: 0L
    val ceiling = if (fromHere) Long.MAX_VALUE else getOrNull(index + 1)?.timestampMs ?: Long.MAX_VALUE
    val deltaMs = atMs.coerceIn(floor, ceiling) - line.timestampMs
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
 * and no line starts before the one above it.
 */
fun List<LyricsLine>.syncedUpTo(lastTapped: Int, original: List<LyricsLine>): List<LyricsLine> {
    val deltaMs = (getOrNull(lastTapped)?.timestampMs ?: return this) - original[lastTapped].timestampMs
    var floorMs = 0L
    return mapIndexed { index, line ->
        val placed = if (index > lastTapped) original[index].movedBy(deltaMs) else line
        val kept = if (placed.timestampMs < floorMs) placed.movedBy(floorMs - placed.timestampMs) else placed
        floorMs = kept.timestampMs
        kept
    }
}
