package dev.loklifay.kitsu.service.cast

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.lanAddress
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.toHex
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.plugins.partialcontent.PartialContent
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Serves queued files to a Cast device behind per-run tokens. Binds `0.0.0.0` because with an always-on
 * VPN the usable interface is not the one the routing table prefers.
 */
@Singleton
class CastMediaServer @Inject constructor() {

    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private var secret: String = ""
    private var port: Int = 0
    private var host: String? = null

    private val published = ConcurrentHashMap<String, File>()

    /** Path → token: the converter runs on the main thread once per queued item, so each is hashed once. */
    private val tokens = ConcurrentHashMap<String, String>()

    private val isRunning: Boolean get() = server != null && host != null

    /** False when there is no LAN address or free port, so local files cannot be cast. */
    @Synchronized
    @Suppress("TooGenericExceptionCaught") // binding fails in many ways; all of them mean "no casting"
    fun start(): Boolean {
        if (isRunning) return true

        val address = lanAddress() ?: return false
        val freePort = findFreePort() ?: return false

        secret = UUID.randomUUID().toString()
        published.clear()
        tokens.clear()

        // No auto-reload watcher, as in WifiTransferService.
        val newServer = embeddedServer(CIO, port = freePort, host = BIND_HOST, watchPaths = emptyList()) {
            install(PartialContent)
            routing {
                get("/media/{token}") {
                    val file = published[call.parameters["token"]]
                    if (file == null || !file.exists()) {
                        call.respond(HttpStatusCode.NotFound)
                        return@get
                    }
                    // Ktor's guess does not know flac or opus, and a wrong type plays as silence.
                    call.respond(LocalFileContent(file, castContentType(file)))
                }
            }
        }

        return try {
            newServer.start(wait = false)
            server = newServer
            port = freePort
            host = address.ip
            true
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Could not start the cast media server", e, category = ErrorCategory.NETWORK)
            runCatching { newServer.stop(0, GRACE_MILLIS) }
            false
        }
    }

    @Synchronized
    fun stop() {
        val running = server
        server = null
        host = null
        port = 0
        published.clear()
        tokens.clear()
        running?.stop(0, GRACE_MILLIS)
    }

    /**
     * Null when the server is not up. Does not touch the disk: it runs on the main thread per queued item,
     * and the route answers 404 for a missing file.
     */
    fun urlFor(file: File): String? {
        val currentHost = host ?: return null
        val token = tokens.getOrPut(file.absolutePath) { tokenFor(file) }
        published[token] = file
        return "http://$currentHost:$port/media/$token"
    }

    /** Stable per file, so re-queuing the same track does not grow the table. */
    private fun tokenFor(file: File): String = MessageDigest.getInstance("SHA-256")
        .digest((secret + file.absolutePath).toByteArray())
        .copyOf(TOKEN_BYTES)
        .toHex()

    private fun findFreePort(): Int? {
        for (candidate in FIRST_PORT..(FIRST_PORT + PORT_SCAN_RANGE)) {
            val free = runCatching {
                ServerSocket().use {
                    it.reuseAddress = true
                    it.bind(InetSocketAddress(BIND_HOST, candidate))
                }
                true
            }.getOrDefault(false)
            if (free) return candidate
        }
        return null
    }

    private companion object {
        const val TAG = "CastMediaServer"
        const val BIND_HOST = "0.0.0.0"
        const val FIRST_PORT = 8092
        const val PORT_SCAN_RANGE = 20
        const val GRACE_MILLIS = 500L
        const val TOKEN_BYTES = 12
    }
}

/** Containers a Cast receiver plays; APE, WMA, AIFF and ALAC are absent on purpose, which also warns the user. */
private val CAST_CONTENT_TYPES = mapOf(
    "mp3" to "audio/mpeg",
    "m4a" to "audio/mp4",
    "aac" to "audio/mp4",
    "mp4" to "audio/mp4",
    "flac" to "audio/flac",
    "ogg" to "audio/ogg",
    "oga" to "audio/ogg",
    "opus" to "audio/ogg",
    "wav" to "audio/wav",
    "webm" to "audio/webm",
)

/** Cast receivers pick the decoder from the content type, so a wrong guess is silence. */
fun castContentType(file: File): ContentType =
    ContentType.parse(CAST_CONTENT_TYPES[file.extension.lowercase()] ?: "application/octet-stream")

/** Checks the container only, not the codec inside. */
fun castSupportsExtension(extension: String): Boolean = extension.lowercase() in CAST_CONTENT_TYPES
