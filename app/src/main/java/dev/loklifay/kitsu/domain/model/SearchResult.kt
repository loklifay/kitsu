package dev.loklifay.kitsu.domain.model

import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.service.LyricsSearchHit

sealed interface SearchResult {
    val relevanceScore: Float

    data class TrackResult(val track: Track, override val relevanceScore: Float = 0f) : SearchResult

    data class AlbumResult(val album: Album, override val relevanceScore: Float = 0f) : SearchResult

    data class ArtistResult(val artist: Artist, override val relevanceScore: Float = 0f) : SearchResult

    data class PlaylistResult(val playlist: Playlist, override val relevanceScore: Float = 0f) : SearchResult

    data class FolderResult(val folder: Folder, override val relevanceScore: Float = 0f) : SearchResult
}

data class SearchResults(
    val tracks: List<SearchResult.TrackResult> = emptyList(),
    val albums: List<SearchResult.AlbumResult> = emptyList(),
    val artists: List<SearchResult.ArtistResult> = emptyList(),
    val playlists: List<SearchResult.PlaylistResult> = emptyList(),
    val folders: List<SearchResult.FolderResult> = emptyList(),
    val lyrics: List<LyricsSearchHit> = emptyList(),
    /** The composer the whole query names, in any spelling; see `composerNamed`. */
    val composer: ComposerWithCount? = null,
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() &&
            albums.isEmpty() &&
            artists.isEmpty() &&
            playlists.isEmpty() &&
            folders.isEmpty() &&
            lyrics.isEmpty() &&
            composer == null

    val totalCount: Int
        get() = tracks.size + albums.size + artists.size + playlists.size + folders.size + lyrics.size +
            (if (composer != null) 1 else 0)
}
