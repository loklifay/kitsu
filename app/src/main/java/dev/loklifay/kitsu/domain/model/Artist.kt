package dev.loklifay.kitsu.domain.model

data class Artist(
    val id: Long = 0,
    val name: String,
    val artworkUri: String? = null,
    val trackCount: Int = 0,
    val albumCount: Int = 0,
    /** From the ARTISTSORT tag of tracks that credit this artist alone. */
    val sortName: String? = null,
)
