package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.BuildConfig
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.creditedArtists
import dev.loklifay.kitsu.domain.service.replace.InterruptedWrites
import dev.loklifay.kitsu.service.WifiTransferForegroundService
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.decodeSampledBitmap
import dev.loklifay.kitsu.util.embeddedPictureOf
import dev.loklifay.kitsu.util.encodeScaled
import dev.loklifay.kitsu.util.uniqueFileName
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.plugins.compression.matchContentType
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.partialcontent.PartialContent
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * LAN HTTP server for the client in `assets/wifi/index.html`, kept alive by [WifiTransferForegroundService].
 * Bound to every interface because the device is often reached through an always-on VPN.
 */
@Singleton
class WifiTransferService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val trackDao: TrackDao,
    private val folderDao: FolderDao,
    private val graphWriter: LibraryGraphWriter,
    private val playlists: WifiPlaylists,
    private val mediaScannerService: MediaScannerService,
    private val fileOperations: WifiFileOperations,
    private val editing: WifiEditing,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val interruptedWrites: InterruptedWrites,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    private val _serverState = MutableStateFlow(ServerState())
    val serverState: StateFlow<ServerState> = _serverState.asStateFlow()

    private val downloads = AtomicInteger(0)
    private val uploads = AtomicInteger(0)
    private val plays = AtomicInteger(0)
    private val bytesServed = AtomicLong(0L)

    private var startedAtMs: Long = 0L
    private var configuredPort: Int = 0
    private var configuredFullAccess: Boolean = false
    private var configuredPinProtected: Boolean = false
    private var configuredFolderEdits: Boolean = false
    private var configuredAddresses: List<NetworkAddress> = emptyList()

    private var trimmedPin: String = ""
    private var authToken: String = ""
    private var csrfToken: String = ""

    // Per-IP login throttling: ip -> (failures, lockedUntilMs).
    private val loginGuards = ConcurrentHashMap<String, LoginGuard>()

    private var cachedIndexHtml: String? = null

    /** Rendered covers by track, size and source: the web list asks for one per row, every time it scrolls. */
    private val artworkCache = object : LruCache<String, ByteArray>(ARTWORK_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    /** Follows the addresses while the server runs, so a cable plugged in later is listed at once. */
    private var addressWatch: Job? = null

    /** Serializes start and stop: a second start during the bind would leave a server nobody can stop. */
    private val lifecycle = Mutex()

    /**
     * False when there is no LAN address, no free port, or the bind fails; [serverState] then stays
     * not-running. [folderEdits] (renaming and deleting whole folders) needs full access and a PIN.
     */
    suspend fun startServer(
        port: Int = DEFAULT_PORT,
        fullAccess: Boolean = false,
        pin: String? = null,
        folderEdits: Boolean = false,
    ): Boolean = lifecycle.withLock { if (server != null) true else start(port, fullAccess, pin, folderEdits) }

    @Suppress("TooGenericExceptionCaught") // Ktor reports a refused bind as any of a dozen engine types.
    private suspend fun start(port: Int, fullAccess: Boolean, pin: String?, folderEdits: Boolean): Boolean {
        val addresses = withContext(Dispatchers.IO) { getAllLocalAddresses() }
        if (addresses.isEmpty()) return false

        val boundPort = withContext(Dispatchers.IO) { findFreePort(BIND_HOST, port) } ?: return false

        trimmedPin = pin?.trim().orEmpty()
        configuredPinProtected = trimmedPin.isNotEmpty()
        configuredFullAccess = grantsWrites(fullAccess, trimmedPin)
        configuredFolderEdits = folderEdits && configuredFullAccess
        authToken = UUID.randomUUID().toString()
        csrfToken = UUID.randomUUID().toString()

        downloads.set(0)
        uploads.set(0)
        plays.set(0)
        bytesServed.set(0L)
        startedAtMs = System.currentTimeMillis()
        configuredPort = boundPort
        configuredAddresses = addresses
        loginGuards.clear()
        artworkCache.evictAll()

        // No auto-reload: Ktor's default watches the working directory with a WatchService whose
        // poller Android's finalizer then trips over after stop.
        val newServer = embeddedServer(CIO, port = boundPort, host = BIND_HOST, watchPaths = emptyList()) {
            install(ContentNegotiation) { json() }
            install(PartialContent)
            install(Compression) {
                // Compress only text/JSON, never the audio streams (wasteful + conflicts with Range).
                gzip { matchContentType(ContentType.Text.Any, ContentType.Application.Json) }
            }
            // Ahead of routing, so a route added later cannot forget it.
            intercept(ApplicationCallPipeline.Plugins) {
                if (!isNumericHost(call.request.headers[HttpHeaders.Host])) {
                    call.respondText("Bad Host", status = HttpStatusCode.Forbidden)
                    finish()
                }
            }
            routing { registerRoutes(configuredFullAccess, configuredFolderEdits) }
        }

        return try {
            newServer.start(wait = false)
            server = newServer
            pushState()
            addressWatch = appScope.launch {
                localIPv4AddressChanges().collect { addresses ->
                    if (addresses.isEmpty() || addresses == configuredAddresses) return@collect
                    configuredAddresses = addresses
                    pushState()
                }
            }
            ContextCompat.startForegroundService(
                context,
                Intent(context, WifiTransferForegroundService::class.java),
            )
            true
        } catch (e: Exception) {
            KitsuLog.e(TAG, "Wi-Fi server failed to start on port $boundPort", e, category = ErrorCategory.NETWORK)
            // Undone like a stop: a server left set would answer the next start as already running.
            dropRunning()
            newServer.stop(0, GRACE_MILLIS)
            false
        }
    }

    /** Off-thread because the engine unwind blocks, non-cancellable because [server] is dropped before it. */
    suspend fun stopServer() {
        withContext(NonCancellable) {
            lifecycle.withLock {
                val runningServer = server
                dropRunning()
                withContext(Dispatchers.IO) { runningServer?.stop(0, GRACE_MILLIS) }
            }
        }
    }

    private fun dropRunning() {
        server = null
        addressWatch?.cancel()
        addressWatch = null
        _serverState.value = ServerState()
    }

    private fun io.ktor.server.routing.Route.registerRoutes(fullAccess: Boolean, folderEdits: Boolean) {
        registerReadRoutes(fullAccess)
        registerPlaylistReadRoutes(guard, playlists)
        if (fullAccess) {
            registerWriteRoutes()
            registerPlaylistWriteRoutes(guard, playlists)
            registerTagRoutes(guard, editing)
            registerTrimRoutes(guard, editing)
        }
        if (folderEdits) registerFolderEditRoutes(guard, fileOperations)
    }

    private val guard = object : WifiCallGuard {
        override suspend fun authed(call: ApplicationCall): Boolean = call.ensureAuthed()
        override suspend fun authedWithCsrf(call: ApplicationCall): Boolean = call.ensureAuthedAndCsrf()
    }

    /**
     * Browsing, artwork and downloads, available in read-only mode too; a route table, so splitting only scatters it.
     */
    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private fun io.ktor.server.routing.Route.registerReadRoutes(fullAccess: Boolean) {
        // Served before the PIN: the page itself draws the PIN screen, and holds nothing of the library.
        get("/") {
            call.respondText(readIndexHtml(), ContentType.Text.Html)
        }

        post("/api/login") {
            val ip = call.clientIp()
            val guard = guardFor(ip)
            if (guard.lockedUntilMs > System.currentTimeMillis()) {
                call.respond(HttpStatusCode.TooManyRequests, ErrorDto(ApiErrorCode.TOO_MANY_ATTEMPTS))
                return@post
            }
            val entered = runCatching { call.receive<LoginRequest>().pin.trim() }.getOrDefault("")
            if (configuredPinProtected && constantTimeEquals(entered, trimmedPin)) {
                guard.reset()
                call.response.cookies.append(AUTH_COOKIE, authToken, path = "/", httpOnly = true)
                call.respond(HttpStatusCode.OK, OkDto())
            } else {
                guard.recordFailure()
                call.respond(HttpStatusCode.Unauthorized, ErrorDto(ApiErrorCode.INVALID_PIN))
            }
        }

        get("/api/status") {
            call.respond(buildStatusDto(fullAccess, authed = call.isAuthed()))
        }

        // Paged: a whole large library as one answer is tens of megabytes built in memory at once.
        get("/api/tracks") {
            if (!call.ensureAuthed()) return@get
            val params = call.request.queryParameters
            val includeHidden = params["hidden"] == "1"
            val afterKey = params["afterKey"]
            val afterId = params["afterId"]?.toLongOrNull() ?: -1L
            val limit = (params["limit"]?.toIntOrNull() ?: TRACK_PAGE_SIZE).coerceIn(1, TRACK_PAGE_SIZE)
            val page = withContext(Dispatchers.IO) {
                val prefs = userPreferencesRepository.scannerPreferences.first()
                val minMs = prefs.minTrackDuration * MILLIS_PER_SECOND
                val maxMs = prefs.maxTrackDuration * MILLIS_PER_MINUTE
                val rows = trackDao.getTracksInDurationRangePage(
                    includeHidden,
                    minMs,
                    maxMs,
                    afterKey.orEmpty(),
                    afterId,
                    limit,
                )
                val total = trackDao.takeIf { afterKey == null }
                    ?.countTracksInDurationRange(includeHidden, minMs, maxMs)
                val last = rows.lastOrNull()?.takeIf { rows.size == limit }
                TrackPageDto(rows.map { it.toDto() }, total, last?.titleKey, last?.id)
            }
            call.respond(page)
        }

        get("/api/folders") {
            if (!call.ensureAuthed()) return@get
            val (folders, holdingTracks) = withContext(Dispatchers.IO) {
                folderDao.getVisibleList() to trackDao.getFolderIdsWithTracks().toHashSet()
            }
            call.respond(
                folders.map {
                    val hiddenOnly = it.trackCount == 0 && it.id in holdingTracks
                    FolderDto(it.id, it.name, it.path, it.parentPath, it.trackCount, hiddenOnly)
                },
            )
        }

        get("/api/artwork/{id}") {
            if (!call.ensureAuthed()) return@get
            val id = call.parameters["id"]?.toLongOrNull()
            val requested = call.request.queryParameters["s"]?.toIntOrNull() ?: DEFAULT_ART_SIZE
            val size = requested.coerceIn(MIN_ART_SIZE, MAX_ART_SIZE)
            val track = id?.let { withContext(Dispatchers.IO) { trackDao.getTrackById(it) } }
            val bytes = track?.let { withContext(Dispatchers.IO) { renderArtwork(it, size) } }
            if (bytes == null) {
                call.respondText("No artwork", status = HttpStatusCode.NotFound)
                return@get
            }
            call.response.headers.append(HttpHeaders.CacheControl, "private, max-age=86400")
            call.respondBytes(bytes, ContentType.Image.JPEG)
        }

        get("/download/{id}") {
            if (!call.ensureAuthed()) return@get
            val track = call.parameters["id"]?.toLongOrNull()
                ?.let { withContext(Dispatchers.IO) { trackDao.getTrackById(it) } }
            val file = track?.let { File(it.filePath) }
            if (file == null || !file.exists()) {
                call.respondText("Not found", status = HttpStatusCode.NotFound)
                return@get
            }
            call.response.headers.append(
                HttpHeaders.ContentDisposition,
                ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, file.name)
                    .toString(),
            )
            call.respondFile(file)
            // Count a real download only on the initial request, not each Range continuation.
            if (call.request.headers[HttpHeaders.Range] == null) {
                downloads.incrementAndGet()
                bytesServed.addAndGet(file.length())
                pushState()
            }
        }

        get("/api/stream/{id}") {
            if (!call.ensureAuthed()) return@get
            val track = call.parameters["id"]?.toLongOrNull()
                ?.let { withContext(Dispatchers.IO) { trackDao.getTrackById(it) } }
            val file = track?.let { File(it.filePath) }
            if (file == null || !file.exists()) {
                call.respondText("Not found", status = HttpStatusCode.NotFound)
                return@get
            }
            call.respondFile(file)
            // The trim editor's preview reads the same stream; it is not listening.
            val preview = call.request.queryParameters["preview"] == "1"
            if (!preview && isPlaybackStart(call.request.headers[HttpHeaders.Range])) {
                plays.incrementAndGet()
                bytesServed.addAndGet(file.length())
                pushState()
            }
        }

        get("/api/zip") {
            if (!call.ensureAuthed()) return@get
            val ids = call.request.queryParameters["ids"]
                ?.split(",")
                ?.mapNotNull { it.trim().toLongOrNull() }
                ?.take(MAX_ZIP_TRACKS)
                .orEmpty()
            call.response.headers.append(
                HttpHeaders.ContentDisposition,
                ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "kitsu.zip")
                    .toString(),
            )
            call.respondOutputStream(contentType = ContentType.Application.Zip) {
                writeZip(ids, this)
            }
            pushState()
        }
    }

    /** Everything that changes files on the device; only registered with full access. */
    @Suppress("LongMethod", "CyclomaticComplexMethod") // declarative route table, see above
    private fun io.ktor.server.routing.Route.registerWriteRoutes() {
        post("/api/upload") {
            if (!call.ensureAuthedAndCsrf()) return@post
            val folderId = call.request.queryParameters["folder"]?.toLongOrNull()
            val targetDir = withContext(Dispatchers.IO) { fileOperations.resolveUploadFolder(folderId) }
            val scanRequest = userPreferencesRepository.scannerPreferences.first().toScanRequest()
            var okCount = 0
            val failed = mutableListOf<FailedUpload>()
            call.receiveMultipart().forEachPart { part ->
                if (part is PartData.FileItem) {
                    val name = File(part.originalFileName.orEmpty()).name
                    val savedPath = fileOperations.saveUploadedPart(part, targetDir)
                    if (savedPath != null) {
                        okCount++
                        if (savedPath.endsWith(CUE_SUFFIX, ignoreCase = true)) {
                            withContext(Dispatchers.IO) { mediaScannerService.scanCueSheet(savedPath, scanRequest) }
                        } else if (savedPath.isNotEmpty()) {
                            withContext(Dispatchers.IO) { mediaScannerService.scanSingleFile(savedPath, scanRequest) }
                        }
                    } else {
                        failed += FailedUpload(name, ApiErrorCode.UPLOAD_REJECTED)
                    }
                }
                part.release()
            }
            uploads.addAndGet(okCount)
            pushState()
            call.respond(UploadResultDto(okCount, failed))
        }

        post("/api/upload/check") {
            if (!call.ensureAuthedAndCsrf()) return@post
            val req = runCatching { call.receive<UploadCheckRequest>() }.getOrNull()
            if (req == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
                return@post
            }
            val duplicates = fileOperations.duplicatesOf(req.folderId, req.files.take(MAX_UPLOAD_CHECK))
            call.respond(UploadCheckResultDto(duplicates))
        }

        post("/api/move") {
            if (!call.ensureAuthedAndCsrf()) return@post
            if (!fileOperations.hasAllFilesAccess()) {
                call.respond(HttpStatusCode.Forbidden, ErrorDto(ApiErrorCode.NEEDS_ALL_FILES_ACCESS))
                return@post
            }
            val req = runCatching { call.receive<MoveRequest>() }.getOrNull()
            val target = req?.let { withContext(Dispatchers.IO) { folderDao.getByIdOnce(it.targetFolderId) } }
            if (req == null || target == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
                return@post
            }
            val moved = withContext(Dispatchers.IO) {
                var count = 0
                for (trackId in req.trackIds) if (fileOperations.moveTrack(trackId, target)) count++
                count
            }
            call.respond(MoveResultDto(moved))
        }

        post("/api/delete") {
            if (!call.ensureAuthedAndCsrf()) return@post
            if (!fileOperations.hasAllFilesAccess()) {
                call.respond(HttpStatusCode.Forbidden, ErrorDto(ApiErrorCode.NEEDS_ALL_FILES_ACCESS))
                return@post
            }
            val req = runCatching { call.receive<DeleteRequest>() }.getOrNull()
            if (req == null || req.trackIds.isEmpty()) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
                return@post
            }
            val deleted = withContext(Dispatchers.IO) { fileOperations.deleteTracks(req.trackIds) }
            call.respond(DeleteResultDto(deleted))
        }

        post("/api/hide") {
            if (!call.ensureAuthedAndCsrf()) return@post
            val req = runCatching { call.receive<FlagRequest>() }.getOrNull()
            if (req == null || req.trackIds.isEmpty()) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
                return@post
            }
            withContext(Dispatchers.IO) { graphWriter.setHidden(req.trackIds, req.value) }
            call.respond(OkDto())
        }

        post("/api/library-hide") {
            if (!call.ensureAuthedAndCsrf()) return@post
            val req = runCatching { call.receive<FlagRequest>() }.getOrNull()
            if (req == null || req.trackIds.isEmpty()) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
                return@post
            }
            withContext(Dispatchers.IO) {
                req.trackIds.chunked(SQL_BIND_CHUNK).forEach { trackDao.setHiddenFromLibrary(it, req.value) }
            }
            call.respond(OkDto())
        }

        post("/api/favorite") {
            if (!call.ensureAuthedAndCsrf()) return@post
            val req = runCatching { call.receive<FlagRequest>() }.getOrNull()
            if (req == null || req.trackIds.isEmpty()) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_REQUEST))
                return@post
            }
            withContext(Dispatchers.IO) { trackDao.setFavorites(req.trackIds, req.value) }
            call.respond(OkDto())
        }

        post("/api/mkdir") {
            if (!call.ensureAuthedAndCsrf()) return@post
            if (!fileOperations.hasAllFilesAccess()) {
                call.respond(HttpStatusCode.Forbidden, ErrorDto(ApiErrorCode.NEEDS_ALL_FILES_ACCESS))
                return@post
            }
            val req = runCatching { call.receive<MkdirRequest>() }.getOrNull()
            val name = req?.name?.let { WifiFileOperations.sanitizeFolderName(it) }
            if (req == null || name == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_NAME))
                return@post
            }
            val folder = withContext(Dispatchers.IO) { fileOperations.createFolder(req.parentId, name) }
            if (folder == null) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.MKDIR_FAILED))
                return@post
            }
            call.respond(
                FolderDto(
                    id = folder.id,
                    name = folder.name,
                    path = folder.path,
                    parentPath = folder.parentPath,
                    trackCount = folder.trackCount,
                    hiddenOnly = false,
                ),
            )
        }

        post("/api/rename") {
            if (!call.ensureAuthedAndCsrf()) return@post
            if (!fileOperations.hasAllFilesAccess()) {
                call.respond(HttpStatusCode.Forbidden, ErrorDto(ApiErrorCode.NEEDS_ALL_FILES_ACCESS))
                return@post
            }
            val req = runCatching { call.receive<RenameRequest>() }.getOrNull()
            if (req == null || req.newName.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.BAD_NAME))
                return@post
            }
            val ok = withContext(Dispatchers.IO) { fileOperations.renameTrack(req.trackId, req.newName.trim()) }
            if (ok) {
                call.respond(OkDto())
            } else {
                call.respond(HttpStatusCode.BadRequest, ErrorDto(ApiErrorCode.RENAME_FAILED))
            }
        }
    }

    private fun ApplicationCall.isAuthed(): Boolean =
        !configuredPinProtected || request.cookies[AUTH_COOKIE] == authToken

    private suspend fun ApplicationCall.ensureAuthed(): Boolean {
        if (isAuthed()) return true
        // The SPA handles the PIN screen itself, so unauthenticated API calls just get a 401.
        respondText("Locked", status = HttpStatusCode.Unauthorized)
        return false
    }

    private suspend fun ApplicationCall.ensureAuthedAndCsrf(): Boolean {
        if (!ensureAuthed()) return false
        val header = request.headers["X-Kitsu-CSRF"].orEmpty()
        if (!constantTimeEquals(header, csrfToken)) {
            respondText("Bad CSRF", status = HttpStatusCode.Forbidden)
            return false
        }
        return true
    }

    // remoteAddress: X-Forwarded-For is client-controlled here, and remoteHost does a blocking reverse lookup.
    private fun ApplicationCall.clientIp(): String = request.local.remoteAddress

    /** Keeps the throttle table from growing without bound on arbitrary sources. */
    private fun guardFor(ip: String): LoginGuard {
        if (loginGuards.size >= MAX_TRACKED_CLIENTS) {
            val cutoff = System.currentTimeMillis()
            loginGuards.entries.removeIf { it.value.lockedUntilMs < cutoff }
            if (loginGuards.size >= MAX_TRACKED_CLIENTS) loginGuards.clear()
        }
        return loginGuards.getOrPut(ip) { LoginGuard() }
    }

    /**
     * A cue image goes in once, with its `.cue` beside it, however many of its tracks were picked.
     * Stops at the first failed write: the client has gone away.
     */
    private suspend fun writeZip(ids: List<Long>, out: OutputStream) {
        val zos = ZipOutputStream(out)
        val used = HashSet<String>()
        val written = HashSet<String>()
        try {
            val files = ids.flatMap { id ->
                val track = withContext(Dispatchers.IO) { trackDao.getTrackById(id) } ?: return@flatMap emptyList()
                listOfNotNull(track.filePath, track.cueSheet?.takeIf { it != track.filePath })
            }
            for (path in files) {
                val file = File(path).takeIf { written.add(path) && it.exists() } ?: continue
                val entryName = uniqueFileName(file.nameWithoutExtension, file.extension) { it in used }
                used += entryName
                zos.putNextEntry(ZipEntry(entryName))
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
                downloads.incrementAndGet()
                bytesServed.addAndGet(file.length())
            }
            zos.finish()
        } catch (e: IOException) {
            KitsuLog.i(TAG, "ZIP download stopped: ${e.message}")
        }
    }

    // MediaMetadataRetriever throws unchecked on a file it cannot open; the row then has no picture.
    @Suppress("TooGenericExceptionCaught")
    private fun renderArtwork(track: TrackEntity, targetSize: Int): ByteArray? {
        val key = "${track.id}:$targetSize:${track.artworkUri}"
        artworkCache.get(key)?.let { return it }
        val bitmap = try {
            track.artworkUri?.let { decodeSampledBitmap(context, Uri.parse(it), targetSize) }
                ?: embeddedPictureOf(track.filePath)
                    ?.let { decodeSampledBitmap(it, targetSize) }
        } catch (e: IOException) {
            KitsuLog.i(TAG, "No artwork for track ${track.id}: ${e.message}")
            null
        } catch (e: RuntimeException) {
            KitsuLog.i(TAG, "No artwork for track ${track.id}: ${e.message}")
            null
        } ?: return null
        return bitmap.encodeScaled(targetSize, Bitmap.CompressFormat.JPEG, JPEG_QUALITY)
            .also { artworkCache.put(key, it) }
    }

    private suspend fun buildStatusDto(fullAccess: Boolean, authed: Boolean): StatusDto {
        // Gated like csrf below: /api/status answers before the PIN.
        val visibleTracks = if (authed) withContext(Dispatchers.IO) { trackDao.getTrackCount().first() } else 0
        return StatusDto(
            running = server != null,
            version = BuildConfig.VERSION_NAME,
            deviceName = Build.MODEL ?: "Android",
            fullAccess = fullAccess,
            pinProtected = configuredPinProtected,
            folderEdits = configuredFolderEdits,
            authed = authed,
            allFilesAccess = fileOperations.hasAllFilesAccess(),
            port = configuredPort,
            addresses = configuredAddresses.map { AddrDto(it.ip, it.type.label) },
            startedAtMs = startedAtMs,
            downloads = downloads.get(),
            uploads = uploads.get(),
            plays = plays.get(),
            bytesServed = bytesServed.get(),
            trackCount = visibleTracks,
            // The restore waits for consent that only the phone can give; the web client tells the user to check it.
            damagedFiles = if (authed) interruptedWrites.awaitingConsent.value.size else 0,
            // Only after the PIN: /api/status is the one unauthenticated route, and anyone could read the token.
            csrf = if (authed) csrfToken else "",
        )
    }

    private fun pushState() {
        if (server == null) return
        _serverState.value = ServerState(
            isRunning = true,
            addresses = configuredAddresses,
            port = configuredPort,
            fullAccess = configuredFullAccess,
            pinProtected = configuredPinProtected,
            startedAtMs = startedAtMs,
            downloads = downloads.get(),
            uploads = uploads.get(),
            plays = plays.get(),
            bytesServed = bytesServed.get(),
        )
    }

    private fun readIndexHtml(): String {
        cachedIndexHtml?.let { return it }
        val html = try {
            context.assets.open("wifi/index.html").bufferedReader().use { it.readText() }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "The web client is missing from the assets", e, category = ErrorCategory.NETWORK)
            FALLBACK_HTML
        }
        cachedIndexHtml = html
        return html
    }

    fun generateQrCode(url: String, size: Int = QR_SIZE): Bitmap {
        val bitMatrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size)
        // One allocation instead of a quarter of a million setPixel calls at the default size.
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                pixels[y * size + x] = if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565)
    }

    fun getAllLocalAddresses(): List<NetworkAddress> = localIPv4Addresses()

    private fun findFreePort(host: String, start: Int): Int? = (start..(start + PORT_SCAN_RANGE)).firstOrNull { port ->
        try {
            ServerSocket().use {
                it.reuseAddress = true
                it.bind(InetSocketAddress(host, port))
            }
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun TrackEntity.toDto(): TrackDto = TrackDto(
        id = id,
        title = title,
        artist = artist,
        artists = creditedArtists(artist),
        album = album,
        genre = genre,
        year = year,
        durationMs = duration,
        sizeBytes = fileSize,
        format = fileName.substringAfterLast('.', "").lowercase().ifBlank { "audio" },
        bitrate = bitrate,
        folderId = folderId,
        favorite = isFavorite,
        hasArt = artworkUri != null,
        hidden = isHidden,
        libraryHidden = hiddenFromLibrary,
        modifiedMs = dateModified,
        cue = cue?.let { CueDto(it.number, it.startUs / MICROS_PER_MILLI, it.endUs?.div(MICROS_PER_MILLI)) },
    )

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private class LoginGuard {
        @Volatile var failures: Int = 0

        @Volatile var lockedUntilMs: Long = 0L

        fun reset() {
            failures = 0
            lockedUntilMs = 0L
        }

        fun recordFailure() {
            failures++
            if (failures >= MAX_LOGIN_FAILURES) {
                val doublings = (failures - MAX_LOGIN_FAILURES).coerceAtMost(MAX_LOCKOUT_DOUBLINGS)
                val backoff = LOCKOUT_BASE_MS * (1L shl doublings)
                lockedUntilMs = System.currentTimeMillis() + backoff
            }
        }
    }

    internal companion object {
        /** Writing is never open to anyone on the network: without a PIN the server stays read-only. */
        fun grantsWrites(fullAccess: Boolean, pin: String?): Boolean = fullAccess && !pin?.trim().isNullOrEmpty()

        /**
         * DNS rebinding needs a hostname in `Host`, so only numeric hosts pass. A list of the start-up
         * interfaces would go stale on a DHCP renew or a VPN reconnect.
         */
        fun isNumericHost(hostHeader: String?): Boolean {
            val raw = hostHeader?.trim().orEmpty()
            if (raw.isEmpty()) return false
            if (raw.startsWith("[")) {
                // The zone id after % names an interface and may be anything; the address may not.
                val literal = raw.substringAfter('[').substringBefore(']').substringBefore('%')
                return literal.isNotEmpty() && literal.all { it in IPV6_ADDRESS_CHARS }
            }
            val host = raw.substringBefore(':')
            if (host == LOOPBACK_NAME) return true
            val octets = host.split('.')
            return octets.size == IPV4_OCTETS &&
                octets.all { part ->
                    part.isNotEmpty() &&
                        part.length <= IPV4_OCTET_DIGITS &&
                        part.all { it.isDigit() } &&
                        part.toInt() <= IPV4_OCTET_MAX
                }
        }

        /**
         * A browser opens an `<audio>` source from byte 0 and seeks with later offsets; Safari first
         * probes `bytes=0-1`, which is not the play yet.
         */
        fun isPlaybackStart(rangeHeader: String?): Boolean {
            val range = rangeHeader?.trim() ?: return true
            if (!range.startsWith(FIRST_BYTE_RANGE)) return false
            val end = range.removePrefix(FIRST_BYTE_RANGE)
            return end.isEmpty() || (end.toLongOrNull() ?: 0L) > 1L
        }

        private const val MICROS_PER_MILLI = 1_000L

        /** Rows per `/api/tracks` page: around a megabyte of JSON. */
        private const val TRACK_PAGE_SIZE = 2_500
        private const val CUE_SUFFIX = ".cue"
        private const val FIRST_BYTE_RANGE = "bytes=0-"

        private const val TAG = "WifiTransferService"
        private const val LOOPBACK_NAME = "localhost"
        private const val IPV4_OCTETS = 4
        private const val IPV4_OCTET_DIGITS = 3
        private const val IPV4_OCTET_MAX = 255
        private const val IPV6_ADDRESS_CHARS = "0123456789abcdefABCDEF:."

        /** How many client addresses the login throttle remembers before it is swept. */
        private const val MAX_TRACKED_CLIENTS = 256

        const val DEFAULT_PORT = 8080

        /** Every interface: the device is often reached through an always-on VPN. */
        private const val BIND_HOST = "0.0.0.0"
        private const val QR_SIZE = 512
        private const val GRACE_MILLIS = 100L
        private const val AUTH_COOKIE = "kitsu_auth"
        private const val DEFAULT_ART_SIZE = 128
        private const val JPEG_QUALITY = 82
        private const val MAX_ZIP_TRACKS = 5000
        private const val MAX_UPLOAD_CHECK = 5000
        private const val PORT_SCAN_RANGE = 15
        private const val MAX_LOGIN_FAILURES = 5
        private const val LOCKOUT_BASE_MS = 3_000L

        /** Caps the exponential login lockout at 32× the base delay. */
        private const val MAX_LOCKOUT_DOUBLINGS = 5
        private const val MIN_ART_SIZE = 48
        private const val MAX_ART_SIZE = 1024
        private const val ARTWORK_CACHE_BYTES = 4 * 1024 * 1024
        private const val MILLIS_PER_SECOND = 1000L
        private const val MILLIS_PER_MINUTE = 60_000L

        private const val FALLBACK_HTML =
            "<!doctype html><meta charset=utf-8><body style=\"font-family:sans-serif;background:#000;" +
                "color:#fff;padding:2rem\">Web UI not built — run the wifi-web build.</body>"
    }
}

@Serializable
private data class LoginRequest(val pin: String = "")

@Serializable
private data class UploadCheckRequest(val folderId: Long? = null, val files: List<UploadCandidate> = emptyList())

@Serializable
private data class UploadCheckResultDto(val duplicates: List<String>)

@Serializable
private data class MoveRequest(val trackIds: List<Long> = emptyList(), val targetFolderId: Long = 0L)

@Serializable
private data class DeleteRequest(val trackIds: List<Long> = emptyList())

/** Sets one flag of the listed tracks (hidden, hidden from the library or favourite) to [value]. */
@Serializable
private data class FlagRequest(val trackIds: List<Long> = emptyList(), val value: Boolean = true)

@Serializable
private data class DeleteResultDto(val deleted: Int)

@Serializable
private data class MkdirRequest(val parentId: Long? = null, val name: String = "")

@Serializable
private data class RenameRequest(val trackId: Long = 0L, val newName: String = "")

@Serializable
private data class TrackDto(
    val id: Long,
    val title: String,
    val artist: String,
    /** What the web client groups its artist list by, split as the library splits it. */
    val artists: List<String>,
    val album: String?,
    val genre: String?,
    val year: Int?,
    val durationMs: Long,
    val sizeBytes: Long,
    val format: String,
    val bitrate: Int?,
    val folderId: Long?,
    val favorite: Boolean,
    val hasArt: Boolean,
    val hidden: Boolean,
    val libraryHidden: Boolean,
    /** Changes when the file is rewritten in place, so the page can tell its cached audio is stale. */
    val modifiedMs: Long,
    /** Set for a track cut out of a cue image: the stream is the whole image, played from [CueDto.startMs]. */
    val cue: CueDto? = null,
)

/** One page of `/api/tracks`; [nextKey] and [nextId] are where the next one starts, null after the last. */
@Serializable
private data class TrackPageDto(
    val items: List<TrackDto>,
    /** Sent with the first page only. */
    val total: Int?,
    val nextKey: String?,
    val nextId: Long?,
)

/** Where in its image a cue track plays; [endMs] null for the end of the file. */
@Serializable
private data class CueDto(val number: Int, val startMs: Long, val endMs: Long?)

/** [hiddenOnly]: every track in it is hidden, unlike an empty folder, which is still an upload target. */
@Serializable
private data class FolderDto(
    val id: Long,
    val name: String,
    val path: String,
    val parentPath: String?,
    val trackCount: Int,
    val hiddenOnly: Boolean,
)

@Serializable
private data class AddrDto(val ip: String, val type: String)

@Serializable
private data class StatusDto(
    val running: Boolean,
    val version: String,
    val deviceName: String,
    val fullAccess: Boolean,
    val pinProtected: Boolean,
    val folderEdits: Boolean,
    val authed: Boolean,
    val allFilesAccess: Boolean,
    val port: Int,
    val addresses: List<AddrDto>,
    val startedAtMs: Long,
    val downloads: Int,
    val uploads: Int,
    val plays: Int,
    val bytesServed: Long,
    val trackCount: Int,
    val damagedFiles: Int,
    val csrf: String,
)

@Serializable
private data class FailedUpload(val name: String, val reason: String)

@Serializable
private data class UploadResultDto(val uploaded: Int, val failed: List<FailedUpload>)

@Serializable
private data class MoveResultDto(val moved: Int)

data class ServerState(
    val isRunning: Boolean = false,
    val addresses: List<NetworkAddress> = emptyList(),
    val port: Int = 0,
    val fullAccess: Boolean = false,
    val pinProtected: Boolean = false,
    val startedAtMs: Long = 0L,
    val downloads: Int = 0,
    val uploads: Int = 0,
    val plays: Int = 0,
    val bytesServed: Long = 0L,
) {
    val primaryUrl: String?
        get() {
            val preferred = addresses.firstOrNull { it.type == NetworkInterfaceType.WIFI }
                ?: addresses.firstOrNull()
            return preferred?.let { "http://${it.ip}:$port" }
        }
}
