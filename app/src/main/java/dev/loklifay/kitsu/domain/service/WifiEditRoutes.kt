package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.service.trim.TrimMode
import io.ktor.http.ContentDisposition
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import java.util.Base64
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

// The Wi-Fi routes that edit files (tags, trims, whole folders), registered by WifiTransferService.

/** Waveform levels go out as integers 0..1000: a tenth of the bytes of the floats. */
private const val PEAK_SCALE = 1000f

/** The tag editor: one track with its cover, or the shared fields of many. */
internal fun Route.registerTagRoutes(guard: WifiCallGuard, editing: WifiEditing) {
    get("/api/tags/lookup") {
        if (!guard.authed(call)) return@get
        val title = call.request.queryParameters["title"].orEmpty()
        val artist = call.request.queryParameters["artist"].orEmpty()
        val album = call.request.queryParameters["album"].orEmpty()
        val found = editing.lookupTags(title, artist, album)
        if (found == null) {
            call.respond(HttpStatusCode.NotFound, ErrorDto(ApiErrorCode.NOT_FOUND))
        } else {
            call.respond(
                LookupDto(found.found?.let(TagFieldsDto::of), found.choices.map(TagFieldsDto::of)),
            )
        }
    }

    get("/api/tags/{id}") {
        if (!guard.authed(call)) return@get
        val tags = call.parameters["id"]?.toLongOrNull()?.let { editing.tagsOf(it) }
        if (tags == null) {
            call.respond(HttpStatusCode.NotFound, ErrorDto(ApiErrorCode.NOT_FOUND))
            return@get
        }
        call.respond(TagsDto(TagFieldsDto.of(tags.fields), tags.fileName, TagFieldsDto.of(tags.fromFileName)))
    }

    post("/api/tags/batch") {
        if (!guard.authedWithCsrf(call)) return@post
        val req = runCatching { call.receive<BatchTagsRequest>() }.getOrNull()
        if (req == null || req.trackIds.isEmpty()) {
            call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
            return@post
        }
        call.respondEdit(editing.saveBatchTags(req.trackIds, req.fields.toUpdate()))
    }

    post("/api/tags/{id}") {
        if (!guard.authedWithCsrf(call)) return@post
        val trackId = call.parameters["id"]?.toLongOrNull()
        val req = runCatching { call.receive<SaveTagsRequest>() }.getOrNull()
        val cover = req?.coverBytes()
        val updates = req?.toUpdate()
        if (trackId == null || updates == null || cover == null) {
            call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
            return@post
        }
        call.respondEdit(editing.saveTags(trackId, updates, cover.getOrNull()))
    }
}

/** The trim editor, the batch trim, and a trimmed copy rendered for download. */
internal fun Route.registerTrimRoutes(guard: WifiCallGuard, editing: WifiEditing) {
    registerTrimRenderRoute(guard, editing)

    get("/api/trim/{id}") {
        if (!guard.authed(call)) return@get
        val source = call.parameters["id"]?.toLongOrNull()?.let { editing.trimSourceOf(it) }
        if (source == null) {
            call.respond(HttpStatusCode.NotFound, ErrorDto(ApiErrorCode.NOT_FOUND))
            return@get
        }
        val peaks = source.peaks?.map { (it.coerceIn(0f, 1f) * PEAK_SCALE).roundToInt() }
        call.respond(TrimSourceDto(source.durationMs, source.lossless, peaks))
    }

    post("/api/trim/batch") {
        if (!guard.authedWithCsrf(call)) return@post
        val req = runCatching { call.receive<BatchTrimRequest>() }.getOrNull()
        val mode = req?.mode?.let { runCatching { TrimMode.valueOf(it) }.getOrNull() }
        if (req == null || mode == null) {
            call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
            return@post
        }
        call.respondEdit(editing.trimBatch(req.trackIds, req.headMs, req.tailMs, mode))
    }

    post("/api/trim/{id}") {
        if (!guard.authedWithCsrf(call)) return@post
        val trackId = call.parameters["id"]?.toLongOrNull()
        val spec = runCatching { call.receive<TrimRequest>() }.getOrNull()?.toSpec()
        if (trackId == null || spec == null) {
            call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
            return@post
        }
        call.respondEdit(editing.trim(trackId, spec))
    }
}

/** A trimmed copy for the browser to download; the file and the library are left as they are. */
private fun Route.registerTrimRenderRoute(guard: WifiCallGuard, editing: WifiEditing) {
    post("/api/trim/{id}/render") {
        if (!guard.authedWithCsrf(call)) return@post
        val trackId = call.parameters["id"]?.toLongOrNull()
        val spec = runCatching { call.receive<TrimRequest>() }.getOrNull()?.toSpec()
        val file = if (trackId != null && spec != null) editing.renderTrim(trackId, spec).getOrNull() else null
        if (file == null) {
            call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
            return@post
        }
        call.response.headers.append(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, file.name)
                .toString(),
        )
        try {
            call.respondFile(file)
        } finally {
            editing.discardRender(file)
        }
    }
}

private suspend fun ApplicationCall.respondEdit(result: WebEdit) = when (result) {
    is WebEdit.Done -> respond(EditResultDto(result.succeeded, result.total, result.output, result.tagsLost))
    WebEdit.NeedsConsent -> respond(HttpStatusCode.Conflict, ErrorDto(ApiErrorCode.NEEDS_CONSENT))
    is WebEdit.Failed -> respond(HttpStatusCode.UnprocessableEntity, ErrorDto(result.error.code))
}

/** Whole-folder renames and deletes: only with the switch on, and only behind a PIN. */
internal fun Route.registerFolderEditRoutes(guard: WifiCallGuard, fileOperations: WifiFileOperations) {
    post("/api/folder/rename") {
        if (!guard.authedWithCsrf(call) || !call.ensureAllFilesAccess(fileOperations)) return@post
        val req = runCatching { call.receive<FolderRenameRequest>() }.getOrNull()
        if (req == null || WifiFileOperations.sanitizeFolderName(req.name) == null) {
            call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_NAME))
            return@post
        }
        when (withContext(Dispatchers.IO) { fileOperations.renameFolder(req.folderId, req.name) }) {
            FolderRename.DONE -> call.respond(OkDto())

            FolderRename.SCANNING -> call.respond(HttpStatusCode.Conflict, ErrorDto(ApiErrorCode.SCAN_RUNNING))

            FolderRename.APP_FOLDER -> call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.APP_FOLDER))

            FolderRename.LEAVES_LIBRARY ->
                call.respond(HttpStatusCode.Conflict, ErrorDto(ApiErrorCode.FOLDER_LEAVES_LIBRARY))

            FolderRename.FAILED -> call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.FOLDER_EDIT_FAILED))
        }
    }

    post("/api/folder/delete") {
        if (!guard.authedWithCsrf(call) || !call.ensureAllFilesAccess(fileOperations)) return@post
        val req = runCatching { call.receive<FolderDeleteRequest>() }.getOrNull()
        if (req == null) {
            call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
            return@post
        }
        val ok = withContext(Dispatchers.IO) { fileOperations.deleteFolder(req.folderId) }
        if (ok) {
            call.respond(OkDto())
        } else {
            call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.FOLDER_EDIT_FAILED))
        }
    }
}

private suspend fun ApplicationCall.ensureAllFilesAccess(fileOperations: WifiFileOperations): Boolean {
    if (fileOperations.hasAllFilesAccess()) return true
    respond(HttpStatusCode.Forbidden, ErrorDto(ApiErrorCode.NEEDS_ALL_FILES_ACCESS))
    return false
}

/**
 * Blank text and a missing number mean "leave as it is".
 * [extended] is keyed by `ExtendedTag` name and carries only the tags to change; a blank value clears.
 */
@Serializable
private data class TagFieldsDto(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val year: Int? = null,
    val genre: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val extended: Map<String, String> = emptyMap(),
    /** Ids a confident MusicBrainz match found; sent back by the page unless the user dropped them. */
    val musicBrainz: MusicBrainzDto? = null,
) {
    fun toUpdate() = TrackMetadataUpdate(
        title = title?.trim()?.ifBlank { null },
        artist = artist?.trim()?.ifBlank { null },
        album = album?.trim()?.ifBlank { null },
        albumArtist = albumArtist?.trim()?.ifBlank { null },
        year = year,
        genre = genre?.trim()?.ifBlank { null },
        trackNumber = trackNumber,
        discNumber = discNumber,
        extended = extended.mapNotNull { (name, value) ->
            ExtendedTag.entries.firstOrNull { it.name == name }?.let { it to value.trim() }
        }.toMap(),
        musicBrainz = musicBrainz?.toIds(),
    )

    companion object {
        fun of(update: TrackMetadataUpdate) = TagFieldsDto(
            title = update.title,
            artist = update.artist,
            album = update.album,
            albumArtist = update.albumArtist,
            year = update.year,
            genre = update.genre,
            trackNumber = update.trackNumber,
            discNumber = update.discNumber,
            extended = update.extended.mapKeys { it.key.name },
            musicBrainz = update.musicBrainz?.let(MusicBrainzDto::of),
        )
    }
}

/** Only well-formed ids are taken back from the page: they go into the file as they are. */
@Serializable
private data class MusicBrainzDto(
    val recordingId: String? = null,
    val releaseTrackId: String? = null,
    val releaseId: String? = null,
    val releaseGroupId: String? = null,
    val artistIds: List<String> = emptyList(),
) {
    fun toIds() = MusicBrainzIds(
        recordingId = recordingId?.takeIf(::isMbid),
        releaseTrackId = releaseTrackId?.takeIf(::isMbid),
        releaseId = releaseId?.takeIf(::isMbid),
        releaseGroupId = releaseGroupId?.takeIf(::isMbid),
        artistIds = artistIds.filter(::isMbid),
    ).takeUnless { it.isEmpty }

    companion object {
        fun of(ids: MusicBrainzIds) = MusicBrainzDto(
            recordingId = ids.recordingId,
            releaseTrackId = ids.releaseTrackId,
            releaseId = ids.releaseId,
            releaseGroupId = ids.releaseGroupId,
            artistIds = ids.artistIds,
        )

        private val MBID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

        private fun isMbid(value: String) = MBID.matches(value)
    }
}

/** [fields] for a recording that matched; [choices] to pick from when none did. */
@Serializable
private data class LookupDto(val fields: TagFieldsDto? = null, val choices: List<TagFieldsDto> = emptyList())

@Serializable
private data class TagsDto(val fields: TagFieldsDto, val fileName: String, val fromFileName: TagFieldsDto)

/**
 * One track's save. [fields] stays raw JSON: a missing key keeps the tag, a blank or null one clears it.
 * [cover] is the new picture as base64; absent keeps the current one.
 */
@Serializable
private data class SaveTagsRequest(val fields: JsonObject = JsonObject(emptyMap()), val cover: String? = null) {
    /** The title, the artist and the track and disc numbers cannot be cleared. */
    fun toUpdate(): TrackMetadataUpdate? {
        val typed = try {
            Json.decodeFromJsonElement<TagFieldsDto>(fields)
        } catch (_: SerializationException) {
            return null
        }
        val update = typed.toUpdate()
        return update.copy(
            album = update.album ?: clearedText("album"),
            albumArtist = update.albumArtist ?: clearedText("albumArtist"),
            genre = update.genre ?: clearedText("genre"),
            clearYear = "year" in fields && typed.year == null,
        )
    }

    private fun clearedText(name: String): String? = "".takeIf { name in fields }

    /** Success(null) keeps the old cover; null means [cover] was sent but is not base64 (a broken request). */
    fun coverBytes(): Result<ByteArray?>? {
        val encoded = cover ?: return Result.success(null)
        return runCatching { Base64.getDecoder().decode(encoded) }.takeIf { it.isSuccess }
    }
}

@Serializable
private data class BatchTagsRequest(val trackIds: List<Long> = emptyList(), val fields: TagFieldsDto = TagFieldsDto())

@Serializable
private data class TrimSourceDto(val durationMs: Long, val lossless: Boolean, val peaks: List<Int>?)

/** Each cut is `[startMs, endMs]`; [mode] names a [TrimMode]. */
@Serializable
private data class TrimRequest(
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val cuts: List<List<Long>> = emptyList(),
    val mode: String = TrimMode.COPY.name,
) {
    fun toSpec(): WebTrimSpec? {
        val trimMode = runCatching { TrimMode.valueOf(mode) }.getOrNull() ?: return null
        val ranges = cuts.filter { it.size == 2 && it[0] < it[1] }.map { it[0]..it[1] }
        return WebTrimSpec(startMs, endMs, ranges, trimMode).takeIf { endMs > startMs }
    }
}

@Serializable
private data class BatchTrimRequest(
    val trackIds: List<Long> = emptyList(),
    val headMs: Long = 0L,
    val tailMs: Long = 0L,
    val mode: String = TrimMode.COPY.name,
)

@Serializable
private data class EditResultDto(
    val succeeded: Int,
    val total: Int,
    val output: String? = null,
    val tagsLost: Boolean = false,
)

@Serializable
private data class FolderRenameRequest(val folderId: Long = 0L, val name: String = "")

@Serializable
private data class FolderDeleteRequest(val folderId: Long = 0L)
