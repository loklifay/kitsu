package dev.loklifay.kitsu.data.remote.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * LRCLIB.net API. Docs: https://lrclib.net/docs
 */
interface LrclibApi {

    /**
     * The first track matching exactly: title and artist are required; an album, when given, must
     * match exactly too, and a duration matches within two seconds.
     */
    @GET("api/get")
    suspend fun getLyrics(
        @Query("track_name") trackName: String,
        @Query("artist_name") artistName: String,
        @Query("album_name") albumName: String? = null,
        @Query("duration") durationSeconds: Int? = null,
    ): LrclibResponse

    @GET("api/search")
    suspend fun searchLyrics(
        @Query("track_name") trackName: String? = null,
        @Query("artist_name") artistName: String? = null,
        @Query("album_name") albumName: String? = null,
        @Query("q") query: String? = null,
    ): List<LrclibResponse>

    @POST("api/request-challenge")
    suspend fun requestChallenge(): LrclibChallenge

    /** Answers 201; the token is `prefix:nonce` from a solved [LrclibChallenge]. */
    @POST("api/publish")
    suspend fun publish(
        @Header("X-Publish-Token") publishToken: String,
        @Body request: LrclibPublishRequest,
    ): Response<Unit>
}

@JsonClass(generateAdapter = true)
data class LrclibChallenge(
    @param:Json(name = "prefix") val prefix: String,
    @param:Json(name = "target") val target: String,
)

@JsonClass(generateAdapter = true)
data class LrclibPublishRequest(
    @param:Json(name = "trackName") val trackName: String,
    @param:Json(name = "artistName") val artistName: String,
    @param:Json(name = "albumName") val albumName: String,
    @param:Json(name = "duration") val duration: Int,
    @param:Json(name = "plainLyrics") val plainLyrics: String,
    @param:Json(name = "syncedLyrics") val syncedLyrics: String,
)

@JsonClass(generateAdapter = true)
data class LrclibResponse(
    @param:Json(name = "id") val id: Long,
    @param:Json(name = "trackName") val trackName: String,
    @param:Json(name = "artistName") val artistName: String,
    @param:Json(name = "albumName") val albumName: String? = null,
    @param:Json(name = "duration") val duration: Double? = null,
    @param:Json(name = "instrumental") val instrumental: Boolean = false,
    @param:Json(name = "plainLyrics") val plainLyrics: String? = null,
    @param:Json(name = "syncedLyrics") val syncedLyrics: String? = null,
)
