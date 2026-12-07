package dev.loklifay.kitsu.service.cast

import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.lanAddress
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.toHex
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Serves queued files to a Cast device behind per-run tokens. Binds `0.0.0.0` because with an always-on
 * VPN the usable interface is not the one the routing table prefers.
 */
@Singleton
class CastMediaServer internal constructor(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val bind: (module: Application.() -> Unit) -> RunningServer?,
) {
    @Inject
    constructor(
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ) : this(scope, ioDispatcher, ::bindLan)

    @Volatile
    private var running: RunningServer? = null
    private var secret: String = ""

    private val published = ConcurrentHashMap<String, File>()

    /** Path → token: the converter runs on the main thread once per queued item, so each is hashed once. */
    private val tokens = ConcurrentHashMap<String, String>()

    /**
     * False when there is no LAN address or free port, so local files cannot be cast. Synchronous: the
     * converter asks for URLs while `CastPlayer` transfers the queue, right after the session starts.
     */
    @Synchronized
    fun start(): Boolean {
        if (running != null) return true

        secret = UUID.randomUUID().toString()
        published.clear()
        tokens.clear()

        running = bind {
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
        return running != null
    }

    /**
     * Hands out no URL from now on; the engine unwinds on IO, which blocks for up to its grace period.
     * A start meanwhile gets an engine of its own, so the unwind never reaches it.
     */
    fun stop() {
        val stopping = synchronized(this) {
            running.also {
                running = null
                published.clear()
                tokens.clear()
            }
        } ?: return
        scope.launch(ioDispatcher) { stopping.stop() }
    }

    /**
     * Null when the server is not up. Does not touch the disk: it runs on the main thread per queued item,
     * and the route answers 404 for a missing file.
     */
    fun urlFor(file: File): String? {
        val server = running ?: return null
        val token = tokens.getOrPut(file.absolutePath) { tokenFor(file) }
        published[token] = file
        return "http://${server.host}:${server.port}/media/$token"
    }

    /** Stable per file, so re-queuing the same track does not grow the table. */
    private fun tokenFor(file: File): String = MessageDigest.getInstance("SHA-256")
        .digest((secret + file.absolutePath).toByteArray())
        .copyOf(TOKEN_BYTES)
        .toHex()

    private companion object {
        const val TOKEN_BYTES = 12
    }
}

/** A started engine: where a receiver reaches it, and [stop], which blocks until it has unwound. */
internal class RunningServer(val host: String, val port: Int, val stop: () -> Unit)

/** Null when there is no LAN address, no free port, or the engine will not start. */
@Suppress("TooGenericExceptionCaught") // binding fails in many ways; all of them mean "no casting"
private fun bindLan(module: Application.() -> Unit): RunningServer? {
    val address = lanAddress() ?: return null
    val freePort = findFreePort() ?: return null
    val server = embeddedServer(CIO, port = freePort, host = BIND_HOST, watchPaths = emptyList(), module = module)
    return try {
        server.start(wait = false)
        RunningServer(address.ip, freePort) { server.stop(0, GRACE_MILLIS) }
    } catch (e: Exception) {
        KitsuLog.w(TAG, "Could not start the cast media server", e, category = ErrorCategory.NETWORK)
        runCatching { server.stop(0, GRACE_MILLIS) }
        null
    }
}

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

private const val TAG = "CastMediaServer"
private const val BIND_HOST = "0.0.0.0"
private const val FIRST_PORT = 8092
private const val PORT_SCAN_RANGE = 20
private const val GRACE_MILLIS = 500L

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
