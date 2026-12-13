package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ExtendedTag
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WifiTagRoutesTest {

    private val guard = mockk<WifiCallGuard> {
        coEvery { authedWithCsrf(any()) } returns true
    }
    private val editing = mockk<WifiEditing> {
        coEvery { saveTags(any(), any(), any()) } returns WebEdit.Done()
        coEvery { saveBatchTags(any(), any()) } returns WebEdit.Done()
    }

    @Test
    fun `emptied fields of one track are cleared, a blank title or artist is kept`() = runTest {
        val fields = """{"title":" ","artist":"","album":"","albumArtist":" ","genre":null,"year":null,""" +
            """"trackNumber":null,"discNumber":null,"extended":{"COMPOSER":""}}"""

        assertEquals(200, post("/api/tags/42", """{"fields":$fields}"""))

        coVerify {
            editing.saveTags(
                42,
                TrackMetadataUpdate(
                    album = "",
                    albumArtist = "",
                    genre = "",
                    clearYear = true,
                    extended = mapOf(ExtendedTag.COMPOSER to ""),
                ),
                null,
            )
        }
    }

    @Test
    fun `fields left out of one track's save are kept`() = runTest {
        assertEquals(200, post("/api/tags/42", """{"fields":{"album":" Nightcall ","year":2010}}"""))

        coVerify { editing.saveTags(42, TrackMetadataUpdate(album = "Nightcall", year = 2010), null) }
    }

    @Test
    fun `blank fields of a batch are kept`() = runTest {
        val fields = """{"artist":"","album":"","albumArtist":"","genre":"","year":null}"""

        assertEquals(200, post("/api/tags/batch", """{"trackIds":[1,2],"fields":$fields}"""))

        coVerify { editing.saveBatchTags(listOf(1, 2), TrackMetadataUpdate()) }
    }

    @Test
    fun `a field of the wrong type is refused before anything is written`() = runTest {
        assertEquals(400, post("/api/tags/42", """{"fields":{"year":"soon"}}"""))

        coVerify(exactly = 0) { editing.saveTags(any(), any(), any()) }
    }

    private suspend fun post(path: String, body: String): Int {
        val server = embeddedServer(CIO, port = 0, host = LOOPBACK) {
            install(ContentNegotiation) { json() }
            routing { registerTagRoutes(guard, editing) }
        }.start(wait = false)
        try {
            val url = URI("http://$LOOPBACK:${server.engine.resolvedConnectors().first().port}$path").toURL()
            return withContext(Dispatchers.IO) {
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
                connection.responseCode.also { connection.disconnect() }
            }
        } finally {
            server.stop(0, 0)
        }
    }

    private companion object {
        const val LOOPBACK = "127.0.0.1"
    }
}
