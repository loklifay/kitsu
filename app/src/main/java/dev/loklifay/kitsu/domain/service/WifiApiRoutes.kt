package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.util.InputTooLargeException
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.readCapped
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveStream
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.serializer

// The public API for external clients such as AI agents, registered by WifiTransferService when the user enabled it.
// A bearer token is the whole authentication: no cookie, PIN or CSRF header of the web client counts here.

private const val TAG = "WifiApi"
private const val DEFAULT_PAGE = 100
private const val MAX_PAGE = 500
private const val DEFAULT_SEARCH = 20
private const val MAX_SEARCH = 100
private const val MAX_STATUS_IDS = 500
private const val MAX_WRITE_ITEMS = 200

/** Enough for a batch of 200 texts of the longest allowed length. */
private const val MAX_BODY_BYTES = 32L * 1024 * 1024

/** `curl -d` sends a form content type, so bodies are read as JSON whatever they are labelled. */
private val apiJson = Json { ignoreUnknownKeys = true }

internal fun Route.registerApiRoutes(api: WifiPublicApi, host: WifiApiHost) {
    route("/api/v1") {
        get("/help") {
            val token = call.authorize(api, ApiScope.READ) ?: return@get
            val params = call.request.queryParameters
            val group = params["route"]?.let { HelpGroup.of(it) ?: return@get call.refuse(ApiErrorCode.BAD_REQUEST) }
            val baseUrl = "http://${call.request.headers[HttpHeaders.Host].orEmpty()}"
            call.respondText(
                WifiApiHelp.render(token.scopes, params["examples"] == "1", group, baseUrl),
                ContentType.Text.Plain,
            )
        }
        registerApiTrackRoutes(api, host)
        registerApiLyricsRoutes(api)
        registerApiTagRoutes(api)
        registerApiPlaylistRoutes(api)
        registerApiFavoriteRoute(api)
        registerApiFileRoutes(api, host)
    }
}

private fun Route.registerApiTrackRoutes(api: WifiPublicApi, host: WifiApiHost) {
    get("/tracks") {
        call.authorize(api, ApiScope.READ) ?: return@get
        val params = call.request.queryParameters
        val limit = params["limit"]?.toIntOrNull()?.coerceIn(1, MAX_PAGE) ?: DEFAULT_PAGE
        val filter = params["lyrics"]?.let { LyricsFilter.of(it) ?: return@get call.refuse(ApiErrorCode.BAD_REQUEST) }
        val page = api.tracks.page(params["cursor"], limit, params["hidden"] == "1", filter)
            ?: return@get call.refuse(ApiErrorCode.BAD_CURSOR)
        call.respond(TrackPageV1(page.tracks.map { it.toV1(page.statuses[it.id]) }, page.next))
    }

    get("/search") {
        call.authorize(api, ApiScope.READ) ?: return@get
        val params = call.request.queryParameters
        val query = params["q"]?.trim().orEmpty()
        if (query.isEmpty()) return@get call.refuse(ApiErrorCode.BAD_REQUEST)
        val limit = params["limit"]?.toIntOrNull()?.coerceIn(1, MAX_SEARCH) ?: DEFAULT_SEARCH
        call.respond(TrackListV1(api.tracks.search(query, limit).map { it.toV1(null) }))
    }

    get("/tracks/{id}") {
        call.authorize(api, ApiScope.READ) ?: return@get
        val track = call.parameters["id"]?.toLongOrNull()?.let { api.tracks.track(it) }
            ?: return@get call.refuse(ApiErrorCode.NOT_FOUND, HttpStatusCode.NotFound)
        call.respond(track.toV1(null))
    }

    get("/tracks/{id}/file") {
        call.authorize(api, ApiScope.READ) ?: return@get
        host.sendTrackFile(call, call.parameters["id"]?.toLongOrNull())
    }

    get("/folders") {
        call.authorize(api, ApiScope.READ) ?: return@get
        call.respond(api.tracks.folders().map { FolderV1(it.id, it.name, it.path, it.trackCount) })
    }
}

private fun Route.registerApiLyricsRoutes(api: WifiPublicApi) {
    post("/lyrics/status") {
        call.authorize(api, ApiScope.READ) ?: return@post
        val req = call.receiveJson<LyricsStatusRequest>() ?: return@post
        if (req.ids.size > MAX_STATUS_IDS) return@post call.refuse(ApiErrorCode.TOO_MANY_ITEMS)
        val statuses = api.lyrics.statuses(req.ids)
        call.respond(
            StatusesV1(
                req.ids.zip(statuses) { id, status ->
                    status?.let { LyricsStatusV1(id, it.state.wire, it.source?.wire) }
                        ?: LyricsStatusV1(id, code = ApiErrorCode.NOT_FOUND)
                },
            ),
        )
    }

    get("/lyrics/{id}") {
        call.authorize(api, ApiScope.READ) ?: return@get
        val id = call.parameters["id"]?.toLongOrNull()
        val lyrics = id?.let { api.lyrics.read(it) }
            ?: return@get call.refuse(ApiErrorCode.NOT_FOUND, HttpStatusCode.NotFound)
        call.respond(LyricsTextV1(id, lyrics.status.state.wire, lyrics.status.source?.wire, lyrics.text))
    }

    post("/lyrics") {
        val token = call.authorize(api, ApiScope.LYRICS) ?: return@post
        val req = call.receiveJson<LyricsWriteRequest>() ?: return@post
        if (req.items.size > MAX_WRITE_ITEMS) return@post call.refuse(ApiErrorCode.TOO_MANY_ITEMS)
        val writes = req.items.map { it.toWrite() ?: return@post call.refuse(ApiErrorCode.BAD_VALUE) }
        val outcomes = api.activity.track(token, ApiWriteKind.LYRICS, writes.size) { onItem ->
            api.lyrics.write(writes, req.lrc, onItem)
        }
        val results = writes.zip(outcomes) { write, outcome -> outcome.toResult(write.trackId) }
        audit(token, "lyrics", results)
        call.respond(ResultsV1(results))
    }
}

private fun Route.registerApiTagRoutes(api: WifiPublicApi) {
    get("/tags/{id}") {
        call.authorize(api, ApiScope.READ) ?: return@get
        val tags = call.parameters["id"]?.toLongOrNull()?.let { api.editing.tagsOf(it) }
            ?: return@get call.refuse(ApiErrorCode.NOT_FOUND, HttpStatusCode.NotFound)
        call.respond(TagsV1.of(tags))
    }

    post("/tags") {
        val token = call.authorize(api, ApiScope.TAGS) ?: return@post
        val req = call.receiveJson<TagWriteRequest>() ?: return@post
        if (req.items.size > MAX_WRITE_ITEMS) return@post call.refuse(ApiErrorCode.TOO_MANY_ITEMS)
        val results = api.activity.track(token, ApiWriteKind.TAGS, req.items.size) { onItem ->
            req.items.map { item -> writeTags(api, item).also { onItem() } }
        }
        audit(token, "tags", results)
        call.respond(ResultsV1(results))
    }
}

private fun Route.registerApiPlaylistRoutes(api: WifiPublicApi) {
    get("/playlists") {
        call.authorize(api, ApiScope.READ) ?: return@get
        call.respond(
            api.playlists.all().map { (playlist, entries) ->
                PlaylistV1(
                    playlist.id,
                    playlist.name,
                    playlist.isSmart,
                    entries.map {
                        EntryV1(it.entryId, it.trackId)
                    },
                )
            },
        )
    }

    post("/playlists") {
        val token = call.authorize(api, ApiScope.PLAYLISTS) ?: return@post
        val req = call.receiveJson<PlaylistCreateV1>() ?: return@post
        val name = req.name.trim()
        if (name.isEmpty()) return@post call.refuse(ApiErrorCode.BAD_NAME)
        val id = api.playlists.create(name, api.tracks.existing(req.trackIds))
        KitsuLog.audit(TAG, "${token.label} created playlist '$name' ($id)")
        call.respond(CreatedV1(id))
    }

    post("/playlists/{id}/add") {
        val token = call.authorize(api, ApiScope.PLAYLISTS) ?: return@post
        val playlistId = call.parameters["id"]?.toLongOrNull() ?: return@post call.refuse(ApiErrorCode.BAD_REQUEST)
        val req = call.receiveJson<TrackIdsV1>() ?: return@post
        val added = api.tracks.existing(req.trackIds)
        if (!api.playlists.add(playlistId, added)) return@post call.refuse(ApiErrorCode.BAD_REQUEST)
        KitsuLog.audit(TAG, "${token.label} added ${added.size} tracks to playlist $playlistId")
        call.respond(OkDto())
    }

    post("/playlists/{id}/remove") {
        val token = call.authorize(api, ApiScope.PLAYLISTS) ?: return@post
        val playlistId = call.parameters["id"]?.toLongOrNull() ?: return@post call.refuse(ApiErrorCode.BAD_REQUEST)
        val req = call.receiveJson<EntryIdsV1>() ?: return@post
        if (!api.playlists.remove(playlistId, req.entryIds)) return@post call.refuse(ApiErrorCode.BAD_REQUEST)
        KitsuLog.audit(TAG, "${token.label} removed ${req.entryIds.size} entries from playlist $playlistId")
        call.respond(OkDto())
    }
}

/** Favourites go with playlists: both are the user's own collections, not the files. */
private fun Route.registerApiFavoriteRoute(api: WifiPublicApi) {
    post("/favorites") {
        val token = call.authorize(api, ApiScope.PLAYLISTS) ?: return@post
        val req = call.receiveJson<FavoritesV1>() ?: return@post
        if (req.trackIds.isEmpty()) return@post call.refuse(ApiErrorCode.BAD_REQUEST)
        val changed = api.tracks.setFavorites(req.trackIds, req.value)
        KitsuLog.audit(TAG, "${token.label} set favourite=${req.value} on $changed tracks")
        call.respond(ChangedV1(changed))
    }
}

private fun Route.registerApiFileRoutes(api: WifiPublicApi, host: WifiApiHost) {
    post("/files/upload") {
        val token = call.authorize(api, ApiScope.FILES) ?: return@post
        val result = host.receiveUploads(call, call.request.queryParameters["folder"]?.toLongOrNull())
        KitsuLog.audit(TAG, "${token.label} uploaded ${result.uploaded} files, ${result.failed.size} refused")
        call.respond(result)
    }

    post("/files/move") {
        val token = call.authorize(api, ApiScope.FILES) ?: return@post
        if (!call.ensureAllFilesAccess(api)) return@post
        val req = call.receiveJson<MoveV1>() ?: return@post
        val target = api.tracks.folder(req.folderId)
        if (target == null || req.trackIds.isEmpty()) return@post call.refuse(ApiErrorCode.BAD_REQUEST)
        val moved = withContext(Dispatchers.IO) { api.fileOperations.moveTracks(req.trackIds, target) }
        KitsuLog.audit(TAG, "${token.label} moved $moved of ${req.trackIds.size} tracks to ${target.path}")
        call.respond(ChangedV1(moved))
    }

    post("/files/rename") {
        val token = call.authorize(api, ApiScope.FILES) ?: return@post
        if (!call.ensureAllFilesAccess(api)) return@post
        val req = call.receiveJson<RenameV1>() ?: return@post
        if (req.name.isBlank()) return@post call.refuse(ApiErrorCode.BAD_NAME)
        val ok = withContext(Dispatchers.IO) { api.fileOperations.renameTrack(req.trackId, req.name.trim()) }
        if (!ok) return@post call.refuse(ApiErrorCode.RENAME_FAILED)
        KitsuLog.audit(TAG, "${token.label} renamed track ${req.trackId} to '${req.name.trim()}'")
        call.respond(OkDto())
    }
}

private suspend fun writeTags(api: WifiPublicApi, item: TagWriteItem): ItemResultV1 =
    when (val edit = WifiApiTags.parse(item.fields)) {
        is ApiTagEdit.Invalid -> ItemResultV1(item.id, false, code = edit.code, field = edit.field)

        is ApiTagEdit.Valid -> when (val done = api.editing.saveTags(item.id, edit.update, null)) {
            is WebEdit.Done -> ItemResultV1(item.id, true)
            WebEdit.NeedsConsent -> ItemResultV1(item.id, false, code = ApiErrorCode.NEEDS_CONSENT)
            is WebEdit.Failed -> ItemResultV1(item.id, false, code = done.error.code)
        }
    }

/**
 * The token when it is known and holds [scope]; otherwise the call is answered and null returned. Any call of a known
 * token counts as its last request, a refused one too.
 */
private suspend fun ApplicationCall.authorize(api: WifiPublicApi, scope: ApiScope): ApiToken? {
    val token = api.tokens.authorize(request.headers[HttpHeaders.Authorization])
    if (token == null) {
        respond(HttpStatusCode.Unauthorized, ErrorDto(ApiErrorCode.UNAUTHORIZED))
        return null
    }
    api.activity.touch(token.id)
    if (scope !in token.scopes) {
        respond(HttpStatusCode.Forbidden, ScopeErrorV1(ApiErrorCode.MISSING_SCOPE, scope.wire))
        return null
    }
    return token
}

private suspend fun ApplicationCall.refuse(code: String, status: HttpStatusCode = HttpStatusCode.BadRequest) =
    respond(status, ErrorDto(code))

private suspend fun ApplicationCall.ensureAllFilesAccess(api: WifiPublicApi): Boolean {
    if (api.fileOperations.hasAllFilesAccess()) return true
    refuse(ApiErrorCode.NEEDS_ALL_FILES_ACCESS, HttpStatusCode.Forbidden)
    return false
}

/** The body as [T]; null once the call has been answered with why it could not be read. */
private suspend inline fun <reified T> ApplicationCall.receiveJson(): T? = receiveJson(serializer<T>())

private suspend fun <T> ApplicationCall.receiveJson(deserializer: KSerializer<T>): T? {
    val body = try {
        withContext(Dispatchers.IO) { receiveStream().readCapped(MAX_BODY_BYTES) }
    } catch (_: InputTooLargeException) {
        refuse(ApiErrorCode.BODY_TOO_LARGE, HttpStatusCode.PayloadTooLarge)
        return null
    } catch (e: IOException) {
        KitsuLog.i(TAG, "Request body not read: ${e.message}")
        refuse(ApiErrorCode.BAD_REQUEST)
        return null
    }
    return try {
        apiJson.decodeFromString(deserializer, body.decodeToString())
    } catch (_: SerializationException) {
        refuse(ApiErrorCode.BAD_REQUEST)
        null
    } catch (_: IllegalArgumentException) {
        refuse(ApiErrorCode.BAD_REQUEST)
        null
    }
}

/** Null for a text that is neither a string nor an explicit null: one left out is a mistake, not a removal. */
private fun LyricsWriteItem.toWrite(): ApiLyricsWrite? = when (val value = text) {
    null -> null
    is JsonNull -> ApiLyricsWrite(id, null)
    else -> (value as? JsonPrimitive)?.takeIf { it.isString }?.let { ApiLyricsWrite(id, it.content) }
}

private fun ApiLyricsOutcome.toResult(trackId: Long) = when (this) {
    is ApiLyricsOutcome.Saved -> ItemResultV1(trackId, true, state = state.wire, lrc = lrcFile)
    ApiLyricsOutcome.Cleared -> ItemResultV1(trackId, true)
    is ApiLyricsOutcome.Refused -> ItemResultV1(trackId, false, code = code)
}

private val ApiToken.label: String
    get() = "Token '$name'"

private fun audit(token: ApiToken, what: String, results: List<ItemResultV1>) {
    if (results.isEmpty()) return
    KitsuLog.audit(TAG, "${token.label} wrote $what: ${results.count { it.ok }} of ${results.size} items")
}

private fun TrackEntity.toV1(lyrics: ApiLyricsStatus?) = TrackV1(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    genre = genre,
    year = year,
    trackNumber = trackNumber,
    discNumber = discNumber,
    durationMs = duration,
    fileName = fileName,
    folderId = folderId,
    favorite = isFavorite,
    cue = cue != null,
    lyrics = lyrics?.let { LyricsStateV1(it.state.wire, it.source?.wire) },
)

private val LyricsOrigin.wire: String
    get() = when (this) {
        LyricsOrigin.USER -> "user"
        LyricsOrigin.LOCAL_FILE -> "lrc"
        LyricsOrigin.EMBEDDED -> "tag"
        LyricsOrigin.ONLINE -> "online"
    }

@Serializable
private data class TrackV1(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: Int?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val durationMs: Long,
    val fileName: String,
    val folderId: Long?,
    val favorite: Boolean,
    /** Cut out of a cue image: its file is the whole album. */
    val cue: Boolean,
    val lyrics: LyricsStateV1? = null,
)

@Serializable
private data class LyricsStateV1(val state: String, val source: String? = null)

@Serializable
private data class TrackPageV1(val items: List<TrackV1>, val next: String?)

@Serializable
private data class TrackListV1(val items: List<TrackV1>)

@Serializable
private data class FolderV1(val id: Long, val name: String, val path: String, val trackCount: Int)

@Serializable
private data class LyricsStatusRequest(val ids: List<Long> = emptyList())

@Serializable
private data class LyricsStatusV1(
    val id: Long,
    val state: String? = null,
    val source: String? = null,
    val code: String? = null,
)

@Serializable
private data class LyricsTextV1(val id: Long, val state: String, val source: String?, val text: String)

/** [text] stays a raw element: left out and `null` mean different things. */
@Serializable
private data class LyricsWriteItem(val id: Long = 0L, val text: JsonElement? = null)

@Serializable
private data class LyricsWriteRequest(val lrc: Boolean = false, val items: List<LyricsWriteItem> = emptyList())

@Serializable
private data class TagWriteItem(val id: Long = 0L, val fields: JsonObject = JsonObject(emptyMap()))

@Serializable
private data class TagWriteRequest(val items: List<TagWriteItem> = emptyList())

@Serializable
private data class ItemResultV1(
    val id: Long,
    val ok: Boolean,
    val state: String? = null,
    val lrc: String? = null,
    val code: String? = null,
    val field: String? = null,
)

@Serializable
private data class StatusesV1(val items: List<LyricsStatusV1>)

@Serializable
private data class ResultsV1(val items: List<ItemResultV1>)

@Serializable
private data class TagsV1(
    val fileName: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: Int?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val extended: Map<String, String>,
) {
    companion object {
        fun of(tags: WebTags) = TagsV1(
            fileName = tags.fileName,
            title = tags.fields.title,
            artist = tags.fields.artist,
            album = tags.fields.album,
            albumArtist = tags.fields.albumArtist,
            genre = tags.fields.genre,
            year = tags.fields.year,
            trackNumber = tags.fields.trackNumber,
            discNumber = tags.fields.discNumber,
            extended = tags.fields.extended.mapKeys { it.key.name },
        )
    }
}

@Serializable
private data class EntryV1(val id: Long, val trackId: Long)

@Serializable
private data class PlaylistV1(val id: Long, val name: String, val smart: Boolean, val entries: List<EntryV1>)

@Serializable
private data class PlaylistCreateV1(val name: String = "", val trackIds: List<Long> = emptyList())

@Serializable
private data class TrackIdsV1(val trackIds: List<Long> = emptyList())

@Serializable
private data class EntryIdsV1(val entryIds: List<Long> = emptyList())

@Serializable
private data class FavoritesV1(val trackIds: List<Long> = emptyList(), val value: Boolean = true)

@Serializable
private data class MoveV1(val trackIds: List<Long> = emptyList(), val folderId: Long = 0L)

@Serializable
private data class RenameV1(val trackId: Long = 0L, val name: String = "")

@Serializable
private data class CreatedV1(val id: Long)

@Serializable
private data class ChangedV1(val changed: Int)

@Serializable
private data class ScopeErrorV1(val code: String, val scope: String)
