package dev.loklifay.kitsu.domain.model

/** An entry taken out of a playlist, with what puts it back where it was. */
data class RemovedEntry(val trackId: Long, val position: Int, val addedAt: Long)
