package dev.loklifay.kitsu.domain.repository

/**
 * The two ways a track is put away: hidden from the whole app, or only from the all-tracks list and
 * the library-wide shuffles.
 */
interface TrackVisibilityRepository {
    suspend fun setHidden(trackId: Long, hidden: Boolean) = setHidden(listOf(trackId), hidden)
    suspend fun setHidden(trackIds: Collection<Long>, hidden: Boolean)
    suspend fun setHiddenFromLibrary(trackId: Long, hidden: Boolean) = setHiddenFromLibrary(listOf(trackId), hidden)
    suspend fun setHiddenFromLibrary(trackIds: Collection<Long>, hidden: Boolean)
}
