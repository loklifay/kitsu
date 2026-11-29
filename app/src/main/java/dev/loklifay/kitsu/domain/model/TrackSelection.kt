package dev.loklifay.kitsu.domain.model

/** What a selection bar shows about the picked tracks, counted in SQL. */
data class SelectionSummary(val count: Int = 0, val favorites: Int = 0, val cueTracks: Int = 0) {
    val allFavorite: Boolean get() = count > 0 && favorites == count

    /** A cue track is part of a file it shares, so a selection holding one cannot trim or delete files. */
    val filesOnly: Boolean get() = cueTracks == 0

    operator fun plus(other: SelectionSummary) =
        SelectionSummary(count + other.count, favorites + other.favorites, cueTracks + other.cueTracks)
}

/** The picked tracks in list order with their [summary]: all a selection bar holds, never the rows. */
data class TrackSelection(val ids: List<Long>, val summary: SelectionSummary) {
    companion object {
        val EMPTY = TrackSelection(emptyList(), SelectionSummary())
    }
}
