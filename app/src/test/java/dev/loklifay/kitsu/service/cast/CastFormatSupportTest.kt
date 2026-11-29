package dev.loklifay.kitsu.service.cast

import dev.loklifay.kitsu.util.Constants
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The app scans more formats than a Cast receiver decodes, and an undecodable track is silent on the
 * TV. Pins which extensions are which, so the warning cannot drift from the media server's table.
 */
class CastFormatSupportTest {

    @Test
    fun `plays the containers a Chromecast supports`() {
        listOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav").forEach {
            assertTrue(castSupportsExtension(it), "expected $it to be castable")
        }
    }

    @Test
    fun `rejects the lossless formats a Chromecast has no decoder for`() {
        listOf("aiff", "wma", "ape", "alac").forEach {
            assertFalse(castSupportsExtension(it), "expected $it not to be castable")
        }
    }

    @Test
    fun `ignores the case of the extension`() {
        assertTrue(castSupportsExtension("FLAC"))
        assertFalse(castSupportsExtension("APE"))
    }

    /**
     * Every scanned container is castable except ALAC hiding in an `.m4a`, which no extension reveals.
     * A new scanned extension breaks this.
     */
    @Test
    fun `every extension the scanner accepts is castable`() {
        val uncastable = Constants.SUPPORTED_EXTENSIONS.filterNot { castSupportsExtension(it) }
        assertEquals(emptyList<String>(), uncastable, "a newly scanned extension needs a verdict here")
    }
}
