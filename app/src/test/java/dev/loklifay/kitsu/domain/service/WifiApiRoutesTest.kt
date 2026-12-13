package dev.loklifay.kitsu.domain.service

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The routes over a real socket: a token is the whole authentication and its scopes the whole authorisation,
 * and a body is read as JSON even when `curl -d` labels it a form.
 */
class WifiApiRoutesTest {

    private val tokens = WifiApiTokens { NOW_MS }
    private val lyrics = mockk<WifiApiLyrics>()
    private val activity = WifiApiActivity { NOW_MS }
    private val api = mockk<WifiPublicApi> {
        every { tokens } returns this@WifiApiRoutesTest.tokens
        every { lyrics } returns this@WifiApiRoutesTest.lyrics
        every { activity } returns this@WifiApiRoutesTest.activity
    }

    @Test
    fun `no token or a stranger's is refused, and a token is refused what its scopes do not cover`() = runTest {
        val reader = tokens.create("Reader", emptySet())

        withServer { base ->
            assertEquals(401, call("$base/api/v1/help", token = null).status)
            assertEquals(401, call("$base/api/v1/help", token = "kitsu_unknown").status)
            val refused = call("$base/api/v1/lyrics", reader.secret, body = """{"items":[]}""")
            assertEquals(403, refused.status)
            assertTrue(refused.body.contains(""""scope":"lyrics""""), refused.body)
        }
        // A refused call of a known token is still its last request; a stranger's leaves no trace.
        assertEquals(mapOf(reader.id to NOW_MS), activity.lastUsed.value)
    }

    @Test
    fun `a body sent the way curl -d sends it is read as JSON`() = runTest {
        val writer = tokens.create("Writer", setOf(ApiScope.LYRICS))
        coEvery { lyrics.write(any(), any(), any()) } returns listOf(ApiLyricsOutcome.Saved(LyricsState.SYNCED, null))

        withServer { base ->
            val answer =
                call("$base/api/v1/lyrics", writer.secret, body = """{"items":[{"id":42,"text":"[00:01.00] One"}]}""")

            assertEquals(200, answer.status)
            assertTrue(answer.body.contains(""""ok":true"""), answer.body)
        }
        coVerify { lyrics.write(listOf(ApiLyricsWrite(42, "[00:01.00] One")), false, any()) }
    }

    @Test
    fun `an item without a text is refused before anything is written`() = runTest {
        val writer = tokens.create("Writer", setOf(ApiScope.LYRICS))

        withServer { base ->
            val answer = call("$base/api/v1/lyrics", writer.secret, body = """{"items":[{"id":42}]}""")

            assertEquals(400, answer.status)
            assertTrue(answer.body.contains(ApiErrorCode.BAD_VALUE), answer.body)
        }
        coVerify(exactly = 0) { lyrics.write(any(), any(), any()) }
    }

    @Test
    fun `the help is plain text and names the address the client used`() = runTest {
        val reader = tokens.create("Reader", emptySet())

        withServer { base ->
            val help = call("$base/api/v1/help?examples=1", reader.secret)

            assertEquals(200, help.status)
            assertTrue(help.body.contains("$base/api/v1/tracks"), help.body)
        }
    }

    private class Answer(val status: Int, val body: String)

    private suspend fun withServer(block: suspend (base: String) -> Unit) {
        val host = mockk<WifiApiHost>()
        val server = embeddedServer(CIO, port = 0, host = LOOPBACK) {
            install(ContentNegotiation) { json() }
            routing { registerApiRoutes(api, host) }
        }.start(wait = false)
        try {
            block("http://$LOOPBACK:${server.engine.resolvedConnectors().first().port}")
        } finally {
            server.stop(0, 0)
        }
    }

    /** A POST when [body] is given, labelled as a form the way `curl -d` labels it. */
    private suspend fun call(url: String, token: String?, body: String? = null): Answer = withContext(Dispatchers.IO) {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status < HTTP_ERRORS) connection.inputStream else connection.errorStream
            Answer(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val NOW_MS = 1_000L
        const val LOOPBACK = "127.0.0.1"
        const val HTTP_ERRORS = 400
    }
}
