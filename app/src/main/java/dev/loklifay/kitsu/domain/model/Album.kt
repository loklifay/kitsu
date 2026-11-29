package dev.loklifay.kitsu.domain.model

data class Album(
    val id: Long = 0,
    val name: String,
    val artist: String? = null,
    /** The tag that holds a compilation together; the first track's artist is not it. */
    val albumArtist: String? = null,
    val year: Int? = null,
    val artworkUri: String? = null,
    val trackCount: Int = 0,
    val totalDuration: Long = 0,
    /** From the tracks' ALBUMSORT tag; what the album list sorts and indexes by when present. */
    val sortName: String? = null,
    /** The sort tag of [artist]'s name, likewise. */
    val artistSortName: String? = null,
)
