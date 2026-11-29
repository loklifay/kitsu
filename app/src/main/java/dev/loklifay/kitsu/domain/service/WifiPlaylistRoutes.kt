package dev.loklifay.kitsu.domain.service

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable

// The Wi-Fi playlist routes, registered by WifiTransferService: reading with any access, writing with full access.

internal fun Route.registerPlaylistReadRoutes(guard: WifiCallGuard, playlists: WifiPlaylists) {
    get("/api/playlists") {
        if (!guard.authed(call)) return@get
        val dtos = playlists.all().map { (playlist, entries) ->
            PlaylistDto(
                id = playlist.id,
                name = playlist.name,
                smart = playlist.isSmart,
                pinned = playlist.isPinned,
                entries = entries.map { PlaylistEntryDto(it.entryId, it.trackId) },
            )
        }
        call.respond(dtos)
    }
}

internal fun Route.registerPlaylistWriteRoutes(guard: WifiCallGuard, playlists: WifiPlaylists) {
    post("/api/playlist/add") {
        if (!guard.authedWithCsrf(call)) return@post
        val req = runCatching { call.receive<PlaylistTracksRequest>() }.getOrNull()
        val ok = req != null && playlists.add(req.playlistId, req.trackIds)
        if (ok) call.respond(OkDto()) else call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
    }

    post("/api/playlist/create") {
        if (!guard.authedWithCsrf(call)) return@post
        val req = runCatching { call.receive<PlaylistCreateRequest>() }.getOrNull()
        val name = req?.name?.trim().orEmpty()
        if (req == null || name.isEmpty()) {
            call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_NAME))
            return@post
        }
        call.respond(CreatedDto(playlists.create(name, req.trackIds)))
    }

    post("/api/playlist/remove") {
        if (!guard.authedWithCsrf(call)) return@post
        val req = runCatching { call.receive<PlaylistEntriesRequest>() }.getOrNull()
        val ok = req != null && playlists.remove(req.playlistId, req.entryIds)
        if (ok) call.respond(OkDto()) else call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
    }

    post("/api/playlist/reorder") {
        if (!guard.authedWithCsrf(call)) return@post
        val req = runCatching { call.receive<PlaylistEntriesRequest>() }.getOrNull()
        val ok = req != null && playlists.reorder(req.playlistId, req.entryIds)
        if (ok) call.respond(OkDto()) else call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
    }
}

@Serializable
private data class PlaylistEntryDto(val id: Long, val trackId: Long)

/** [entries] are in playlist order; a track may stand in it more than once. */
@Serializable
private data class PlaylistDto(
    val id: Long,
    val name: String,
    val smart: Boolean,
    val pinned: Boolean,
    val entries: List<PlaylistEntryDto>,
)

@Serializable
private data class PlaylistTracksRequest(val playlistId: Long = 0L, val trackIds: List<Long> = emptyList())

/** For a removal, the entries to drop; for a reorder, every entry of the playlist in its new order. */
@Serializable
private data class PlaylistEntriesRequest(val playlistId: Long = 0L, val entryIds: List<Long> = emptyList())

@Serializable
private data class PlaylistCreateRequest(val name: String = "", val trackIds: List<Long> = emptyList())

@Serializable
private data class CreatedDto(val id: Long)
