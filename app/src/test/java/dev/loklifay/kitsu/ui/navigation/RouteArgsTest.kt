package dev.loklifay.kitsu.ui.navigation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RouteArgsTest {

    @Test
    fun `a content uri survives the round trip`() {
        val uri = "content://com.android.providers.downloads.documents/document/msf%3A1000000123"

        assertEquals(uri, decodeRouteArg(encodeRouteArg(uri)))
    }

    @Test
    fun `the encoded form has nothing a url decoder would touch`() {
        val encoded = encodeRouteArg("content://x/y?a=b&c=d /плейлист.m3u")

        assertTrue(encoded.all { it.isLetterOrDigit() || it == '-' || it == '_' }) { encoded }
    }

    @Test
    fun `cyrillic file names survive`() {
        val uri = "file:///storage/emulated/0/Music/Мой список.m3u8"

        assertEquals(uri, decodeRouteArg(encodeRouteArg(uri)))
    }

    @Test
    fun `something that is not base64 is passed through instead of crashing`() {
        assertEquals("content://plain", decodeRouteArg("content://plain"))
    }
}
