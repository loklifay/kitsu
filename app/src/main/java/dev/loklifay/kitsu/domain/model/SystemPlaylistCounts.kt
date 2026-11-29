package dev.loklifay.kitsu.domain.model

/** How many visible tracks each system playlist holds before its own limit is applied. */
data class SystemPlaylistCounts(
    val favorites: Int = 0,
    val recentlyPlayed: Int = 0,
    val mostPlayed: Int = 0,
    val recentlyAdded: Int = 0,
)
