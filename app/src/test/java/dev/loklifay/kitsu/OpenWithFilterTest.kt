package dev.loklifay.kitsu

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PatternMatcher
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.util.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OpenWithFilterTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `a source without a type is offered every supported extension`() {
        val offered = Constants.SUPPORTED_EXTENSIONS.filter { opens("content://files/music/song.$it", type = null) }

        assertEquals(Constants.SUPPORTED_EXTENSIONS.toList(), offered)
        assertTrue(opens("file:///storage/emulated/0/Music/song.flac", type = null))
        assertTrue(opens("content://files/music/SONG.FLAC", type = null))
    }

    @Test
    fun `a file of a generic type is told by its extension`() {
        assertTrue(opens("content://files/music/song.flac", type = "application/octet-stream"))
        assertTrue(opens("file:///storage/emulated/0/Music/song.mp3", type = "application/octet-stream"))
    }

    @Test
    fun `an audio type needs no extension`() {
        assertTrue(opens("content://media/external/audio/media/12", type = "audio/flac"))
    }

    @Test
    fun `another file is not offered`() {
        assertEquals(false, opens("content://files/docs/report.pdf", type = null))
        assertEquals(false, opens("content://files/docs/report.pdf", type = "application/octet-stream"))
        assertEquals(false, opens("content://files/docs/song.mp3.zip", type = null))
        assertEquals(false, opens("https://example.com/song.mp3", type = null))
    }

    @Test
    fun `dots earlier in the path do not hide the extension`() {
        val path = "/storage/emulated/0/Music/Artist feat. Guest/01. Song.mp3"

        assertTrue(opens("file://${Uri.encode(path, "/")}", type = null))
        assertTrue(opens("content://files$path", type = "application/octet-stream"))
        // Android 11 and older support only the patterns.
        extensionFilters().forEach { filter ->
            val patterns = filter.pathPatterns()
            assertTrue(patterns.any { it.match(path) })
            assertTrue(patterns.none { it.match("/docs/v1.2/report.pdf") })
        }
    }

    private fun opens(uri: String, type: String?): Boolean = filters(uri, type).isNotEmpty()

    private fun extensionFilters() = listOf(null, "application/octet-stream")
        .flatMap { filters("content://files/song.mp3", it) }
        .also { assertEquals(2, it.size) }

    private fun IntentFilter.pathPatterns(): List<PatternMatcher> =
        (0 until countDataPaths()).map(::getDataPath).filter { it.type == PatternMatcher.PATTERN_SIMPLE_GLOB }

    private fun filters(uri: String, type: String?): List<IntentFilter> {
        val intent = Intent(Intent.ACTION_VIEW)
            .addCategory(Intent.CATEGORY_DEFAULT)
            .setDataAndType(Uri.parse(uri), type)
            .setPackage(context.packageName)
        return context.packageManager.queryIntentActivities(intent, PackageManager.GET_RESOLVED_FILTER)
            .map { it.filter }
    }
}
