package dev.loklifay.kitsu.domain.model

/** A track list's ids in drawn order, read instead of loaded rows: 100 000 tracks are 800 KB of ids, not 100 MB. */
class TrackOrder(
    val ids: LongArray,
    /** The letter each row files under on the rail; null when the list is not ordered by a name. */
    val letters: RailLetters? = null,
    /** Headed runs covering [ids] in order; null for a plain list. */
    val runs: List<TrackRun>? = null,
    /** The rows' summed length, where the list's header shows one; zero otherwise. */
    val totalDurationMs: Long = 0,
    /** A playlist's entry behind each row, parallel to [ids]: a track can sit in a playlist twice. */
    val entryIds: LongArray? = null,
    /** A heading drawn inside the row it starts, by row: the work a run of movements belongs to. */
    val headings: Map<Int, String> = emptyMap(),
) {
    val size: Int get() = ids.size

    /** Rows plus one header per run: what a lazy list counts. */
    val entryCount: Int = ids.size + (runs?.size ?: 0)

    fun entryAt(position: Int): OrderEntry {
        val runs = runs ?: return OrderEntry.Row(position)
        val run = runIndexAtPosition(runs, position)
        val header = runs[run].start + run
        return if (position == header) OrderEntry.Header(run) else OrderEntry.Row(position - run - 1)
    }

    fun positionOfRow(row: Int): Int {
        val runs = runs ?: return row
        var low = 0
        var high = runs.lastIndex
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (runs[mid].start <= row) low = mid else high = mid - 1
        }
        return row + low + 1
    }

    /** The first row showing [trackId], or -1. */
    fun rowOf(trackId: Long): Int = ids.indexOf(trackId)

    fun idsOf(run: TrackRun): LongArray = ids.copyOfRange(run.start, run.start + run.size)

    private fun runIndexAtPosition(runs: List<TrackRun>, position: Int): Int {
        var low = 0
        var high = runs.lastIndex
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (runs[mid].start + mid <= position) low = mid else high = mid - 1
        }
        return low
    }

    companion object {
        val EMPTY = TrackOrder(LongArray(0))
    }
}

/**
 * One headed run of a grouped list. [label] is the value the group shares as tagged (the artist
 * credit, album name, year, genre or composer) and is blank for tracks without it.
 */
data class TrackRun(val label: String, val start: Int, val size: Int)

sealed interface OrderEntry {
    data class Header(val run: Int) : OrderEntry

    data class Row(val row: Int) : OrderEntry
}

/** The letter of each row of a list ordered by a name, as the A–Z rail files it. */
class RailLetters(private val letters: CharArray) {

    val available: Set<Char> by lazy(LazyThreadSafetyMode.PUBLICATION) { letters.toSet() }

    fun at(row: Int): Char? = letters.getOrNull(row)

    fun firstRowOf(letter: Char): Int = letters.indexOf(letter)

    companion object {
        /** [sortKey] is the folded form the list is ordered by, so the rail files a row where it sorts. */
        inline fun <T> of(items: List<T>, sortKey: (T) -> String?): RailLetters =
            RailLetters(CharArray(items.size) { sortKey(items[it]).indexLetter })
    }
}

/** The rail row of a sort key: its first letter, or '#' for everything else. */
val String?.indexLetter: Char
    get() = this?.firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() } ?: '#'

/** "Shuffle" over an order: the ids in a random order, the order itself untouched. */
fun LongArray.shuffledCopy(): LongArray = copyOf().apply { shuffle() }

/**
 * Rows read by id (which come back once each, unordered) laid out as [ids]: a repeated id repeats its row,
 * an id with no row is left out.
 */
fun List<Track>.inIdOrder(ids: List<Long>): List<Track> {
    val byId = associateBy(Track::id)
    return ids.mapNotNull(byId::get)
}

/** Where entry [index] of [ids] lands in their [inIdOrder] list, or the next entry that has a row. */
fun List<Track>.indexOfEntry(ids: List<Long>, index: Int): Int {
    val found = mapTo(HashSet(), Track::id)
    return ids.subList(0, index).count { it in found }.coerceAtMost(lastIndex).coerceAtLeast(0)
}
