package dev.loklifay.kitsu.data.remote.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * iTunes Search API: no key.
 * Docs: https://performance-partners.apple.com/search-api
 */
interface ITunesApi {

    @GET("search")
    suspend fun searchAlbums(
        @Query("term") term: String,
        @Query("entity") entity: String = "album",
        @Query("limit") limit: Int = SEARCH_LIMIT,
    ): ITunesSearchResponse
}

@JsonClass(generateAdapter = true)
data class ITunesSearchResponse(@param:Json(name = "results") val results: List<ITunesAlbum> = emptyList())

@JsonClass(generateAdapter = true)
data class ITunesAlbum(
    @param:Json(name = "collectionName") val collectionName: String? = null,
    @param:Json(name = "artistName") val artistName: String? = null,
    @param:Json(name = "artworkUrl100") val artworkUrl100: String? = null,
)

/**
 * Deezer public search: no key. Returns covers and artist photos up to 1000×1000.
 * Docs: https://developers.deezer.com/api/search
 */
interface DeezerApi {

    @GET("search/album")
    suspend fun searchAlbums(
        @Query("q") query: String,
        @Query("limit") limit: Int = SEARCH_LIMIT,
    ): DeezerSearchResponse

    @GET("search/artist")
    suspend fun searchArtists(
        @Query("q") query: String,
        @Query("limit") limit: Int = SEARCH_LIMIT,
    ): DeezerArtistSearchResponse
}

@JsonClass(generateAdapter = true)
data class DeezerSearchResponse(@param:Json(name = "data") val data: List<DeezerAlbum> = emptyList())

@JsonClass(generateAdapter = true)
data class DeezerAlbum(
    @param:Json(name = "title") val title: String? = null,
    @param:Json(name = "cover_xl") val coverXl: String? = null,
    @param:Json(name = "cover_big") val coverBig: String? = null,
    @param:Json(name = "artist") val artist: DeezerArtist? = null,
)

@JsonClass(generateAdapter = true)
data class DeezerArtist(@param:Json(name = "name") val name: String? = null)

@JsonClass(generateAdapter = true)
data class DeezerArtistSearchResponse(@param:Json(name = "data") val data: List<DeezerArtistResult> = emptyList())

@JsonClass(generateAdapter = true)
data class DeezerArtistResult(
    @param:Json(name = "name") val name: String? = null,
    @param:Json(name = "picture_xl") val pictureXl: String? = null,
    @param:Json(name = "picture_big") val pictureBig: String? = null,
)

/**
 * MusicBrainz release search; the cover comes from the Cover Art Archive by release MBID. Both need a
 * descriptive User-Agent and at most one request per second. https://musicbrainz.org/doc/MusicBrainz_API
 */
interface MusicBrainzApi {

    @GET("ws/2/release/")
    suspend fun searchReleases(
        @Query("query") query: String,
        @Query("fmt") format: String = "json",
        @Query("limit") limit: Int = SEARCH_LIMIT,
    ): MusicBrainzReleaseResponse
}

@JsonClass(generateAdapter = true)
data class MusicBrainzReleaseResponse(
    @param:Json(name = "releases") val releases: List<MusicBrainzRelease> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class MusicBrainzRelease(
    @param:Json(name = "id") val id: String,
    @param:Json(name = "title") val title: String? = null,
    @param:Json(name = "artist-credit") val artistCredit: List<MusicBrainzArtistCredit> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class MusicBrainzArtistCredit(
    @param:Json(name = "name") val name: String? = null,
    @param:Json(name = "artist") val artist: MusicBrainzEntityRef? = null,
)

/** Any MusicBrainz entity a search answer points at by id: an artist, a release group. */
@JsonClass(generateAdapter = true)
data class MusicBrainzEntityRef(@param:Json(name = "id") val id: String? = null)

/**
 * MusicBrainz recording search, used for tag editor suggestions; shares the client and User-Agent above.
 */
interface MusicBrainzRecordingApi {

    @GET("ws/2/recording/")
    suspend fun searchRecordings(
        @Query("query") query: String,
        @Query("fmt") format: String = "json",
        @Query("limit") limit: Int = 1,
    ): MusicBrainzRecordingResponse
}

@JsonClass(generateAdapter = true)
data class MusicBrainzRecordingResponse(
    @param:Json(name = "recordings") val recordings: List<MusicBrainzRecording> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class MusicBrainzRecording(
    @param:Json(name = "id") val id: String? = null,
    @param:Json(name = "title") val title: String? = null,
    @param:Json(name = "artist-credit") val artistCredit: List<MusicBrainzArtistCredit> = emptyList(),
    @param:Json(name = "releases") val releases: List<MusicBrainzRecordingRelease> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class MusicBrainzRecordingRelease(
    @param:Json(name = "id") val id: String? = null,
    @param:Json(name = "title") val title: String? = null,
    @param:Json(name = "date") val date: String? = null,
    @param:Json(name = "release-group") val releaseGroup: MusicBrainzEntityRef? = null,
    @param:Json(name = "media") val media: List<MusicBrainzMedium> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class MusicBrainzMedium(@param:Json(name = "track") val tracks: List<MusicBrainzMediumTrack> = emptyList())

@JsonClass(generateAdapter = true)
data class MusicBrainzMediumTrack(
    @param:Json(name = "id") val id: String? = null,
    @param:Json(name = "number") val number: String? = null,
)

private const val SEARCH_LIMIT = 5
