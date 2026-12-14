package dev.loklifay.kitsu.service.cast

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CastDocumentServingTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val opened = mutableListOf<AssetFileDescriptor>()
    private val resolver = mockk<ContentResolver>()
    private val documents = CastDocuments(mockk<Context> { every { contentResolver } returns resolver })
    private val server = CastMediaServer(CoroutineScope(Dispatchers.IO), Dispatchers.IO, documents) { module ->
        val port = ServerSocket(0).use { it.localPort }
        val engine = embeddedServer(CIO, port = port, host = HOST, watchPaths = emptyList(), module = module)
        engine.start(wait = false)
        RunningServer(HOST, port) { engine.stop(0, 0) }
    }
    private val bytes = ByteArray(200_000) { (it % 251).toByte() }

    @Before
    fun setUp() {
        val file = folder.newFile("song").apply { writeBytes(bytes) }
        every { resolver.openAssetFileDescriptor(uri, "r") } answers {
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            AssetFileDescriptor(descriptor, 0L, file.length()).also(opened::add)
        }
        server.start()
    }

    @After
    fun tearDown() = server.stop()

    @Test
    fun `a document is served whole and in ranges`() {
        val url = checkNotNull(server.urlFor(document()))

        val whole = request(url)
        assertEquals(HttpURLConnection.HTTP_OK, whole.responseCode)
        assertEquals("audio/mpeg", whole.contentType)
        assertArrayEquals(bytes, whole.inputStream.use { it.readBytes() })

        val part = request(url, range = "bytes=150000-150099")
        assertEquals(HttpURLConnection.HTTP_PARTIAL, part.responseCode)
        assertArrayEquals(bytes.copyOfRange(150_000, 150_100), part.inputStream.use { it.readBytes() })

        assertTrue(opened.isNotEmpty())
        assertTrue(opened.none { it.fileDescriptor.valid() })
    }

    @Test
    fun `a document whose provider gives no length is not found and counts as unplayable`() {
        val pipe = Uri.parse("content://files/pipe")
        every { resolver.openAssetFileDescriptor(pipe, "r") } answers {
            val (read, write) = ParcelFileDescriptor.createPipe()
            write.close()
            AssetFileDescriptor(read, 0L, AssetFileDescriptor.UNKNOWN_LENGTH).also(opened::add)
        }
        val source = CastSource.Document(pipe, "audio/mpeg")

        assertEquals(
            HttpURLConnection.HTTP_NOT_FOUND,
            request(checkNotNull(server.urlFor(source))).responseCode,
        )
        assertFalse(castCanPlay(source, documents))
        assertTrue(castCanPlay(document(), documents))
    }

    @Test
    fun `only what was published can be read`() {
        val url = checkNotNull(server.urlFor(document()))

        assertEquals(HttpURLConnection.HTTP_NOT_FOUND, request("${url}0").responseCode)
    }

    @Test
    fun `an opened file URI is a file, and a document keeps its type`() {
        assertEquals(CastSource.LocalFile(File("/music/a #1.mp3")), CastSource.of(item("file:///music/a%20%231.mp3")))
        assertEquals(document(), CastSource.of(item(uri.toString())))
    }

    private fun document() = CastSource.Document(uri, "audio/mpeg")

    private fun item(path: String): MediaItem = Track(
        id = -1L,
        title = "Song",
        artist = "",
        duration = 0L,
        filePath = path,
        fileName = "song",
        fileSize = 0L,
        mimeType = "audio/mpeg",
    ).toMediaItem(unknownArtist = "")

    private fun request(url: String, range: String? = null) =
        (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            range?.let { setRequestProperty("Range", it) }
        }

    private companion object {
        const val HOST = "127.0.0.1"
        val uri: Uri = Uri.parse("content://files/song")
    }
}
