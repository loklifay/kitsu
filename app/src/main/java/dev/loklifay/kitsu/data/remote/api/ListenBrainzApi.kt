package dev.loklifay.kitsu.data.remote.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

/**
 * ListenBrainz API. Docs: https://listenbrainz.readthedocs.io/en/latest/users/api/
 */
interface ListenBrainzApi {

    @GET("1/validate-token")
    suspend fun validateToken(@Header("Authorization") auth: String): ListenBrainzValidateResponse

    @POST("1/submit-listens")
    suspend fun submitListen(
        @Header("Authorization") auth: String,
        @Body payload: ListenBrainzSubmission,
    ): ListenBrainzSubmitResponse
}

@JsonClass(generateAdapter = true)
data class ListenBrainzValidateResponse(
    @param:Json(name = "code") val code: Int,
    @param:Json(name = "message") val message: String,
    @param:Json(name = "valid") val valid: Boolean = false,
    @param:Json(name = "user_name") val userName: String? = null,
)

@JsonClass(generateAdapter = true)
data class ListenBrainzSubmission(
    @param:Json(name = "listen_type") val listenType: String,
    @param:Json(name = "payload") val payload: List<ListenBrainzListen>,
)

@JsonClass(generateAdapter = true)
data class ListenBrainzListen(
    @param:Json(name = "listened_at") val listenedAt: Long? = null,
    @param:Json(name = "track_metadata") val trackMetadata: ListenBrainzTrackMetadata,
)

@JsonClass(generateAdapter = true)
data class ListenBrainzTrackMetadata(
    @param:Json(name = "artist_name") val artistName: String,
    @param:Json(name = "track_name") val trackName: String,
    @param:Json(name = "release_name") val releaseName: String? = null,
    @param:Json(name = "additional_info") val additionalInfo: ListenBrainzAdditionalInfo? = null,
)

/** The MusicBrainz ids tie a listen to the exact recording rather than to how its name is spelled. */
@JsonClass(generateAdapter = true)
data class ListenBrainzAdditionalInfo(
    @param:Json(name = "duration_ms") val durationMs: Long? = null,
    @param:Json(name = "tracknumber") val trackNumber: Int? = null,
    @param:Json(name = "media_player") val mediaPlayer: String = "Kitsu",
    @param:Json(name = "recording_mbid") val recordingMbid: String? = null,
    @param:Json(name = "track_mbid") val trackMbid: String? = null,
    @param:Json(name = "release_mbid") val releaseMbid: String? = null,
    @param:Json(name = "release_group_mbid") val releaseGroupMbid: String? = null,
    @param:Json(name = "artist_mbids") val artistMbids: List<String>? = null,
    @param:Json(name = "work_mbids") val workMbids: List<String>? = null,
)

@JsonClass(generateAdapter = true)
data class ListenBrainzSubmitResponse(@param:Json(name = "status") val status: String)
