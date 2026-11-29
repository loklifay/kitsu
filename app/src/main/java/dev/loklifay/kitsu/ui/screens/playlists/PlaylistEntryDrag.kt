package dev.loklifay.kitsu.ui.screens.playlists

import dev.loklifay.kitsu.domain.model.TrackOrder

/**
 * A row dragged over its original order: drawn at [to] while it stays at [from] in [base], so a paged list
 * never moves rows in memory. [held] is false once the finger has lifted and the move is being written.
 */
internal data class PlaylistEntryDrag(val base: TrackOrder, val from: Int, val to: Int, val held: Boolean = true) {
    fun sourceOf(index: Int): Int = when {
        index == to -> from
        from < to && index in from until to -> index + 1
        to < from && index in (to + 1)..from -> index - 1
        else -> index
    }

    /** The dragged entry, the entry it lands next to and whether after it; null when it did not move. */
    fun move(): EntryMove? {
        val entries = base.entryIds ?: return null
        if (from == to || from !in entries.indices || to !in entries.indices) return null
        return EntryMove(entries[from], entries[to], after = to > from)
    }
}

internal data class EntryMove(val entryId: Long, val anchorEntryId: Long, val after: Boolean)
