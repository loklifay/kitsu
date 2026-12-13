package dev.loklifay.kitsu.domain.service

import io.ktor.server.application.ApplicationCall
import javax.inject.Inject
import javax.inject.Singleton

/** What the public API takes from the Wi-Fi server itself: the counted download and the upload it already serves. */
internal interface WifiApiHost {
    suspend fun sendTrackFile(call: ApplicationCall, trackId: Long?)

    suspend fun receiveUploads(call: ApplicationCall, folderId: Long?): UploadResultDto
}

/** Everything `/api/v1` reaches, in one place, so the server takes one dependency for it. */
@Singleton
class WifiPublicApi @Inject constructor(
    val tokens: WifiApiTokens,
    val activity: WifiApiActivity,
    internal val tracks: WifiApiTracks,
    internal val lyrics: WifiApiLyrics,
    internal val editing: WifiEditing,
    internal val playlists: WifiPlaylists,
    internal val fileOperations: WifiFileOperations,
)
