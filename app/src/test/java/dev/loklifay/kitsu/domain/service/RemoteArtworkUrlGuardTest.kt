package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The URL comes from a third-party answer and its body is buffered whole, so only https on known hosts is fetched. */
class RemoteArtworkUrlGuardTest {

    @Test
    fun `accepts the CDN hosts the three sources answer with`() {
        assertTrue(isAllowedArtworkUrl("https://is1-ssl.mzstatic.com/image/thumb/x/600x600bb.jpg"))
        assertTrue(isAllowedArtworkUrl("https://e-cdns-images.dzcdn.net/images/cover/x/1000x1000.jpg"))
        assertTrue(isAllowedArtworkUrl("https://coverartarchive.org/release/abc/front-500"))
    }

    @Test
    fun `accepts the Internet Archive the Cover Art Archive redirects to`() {
        assertTrue(isAllowedArtworkUrl("https://ia800207.us.archive.org/13/items/mbid-abc/cover.jpg"))
    }

    @Test
    fun `refuses a host none of the sources use`() {
        assertFalse(isAllowedArtworkUrl("https://example.com/cover.jpg"))
    }

    @Test
    fun `refuses a host that merely starts with a known one`() {
        assertFalse(isAllowedArtworkUrl("https://mzstatic.com.example.com/cover.jpg"))
    }

    @Test
    fun `refuses plain http, so the bytes cannot be swapped in transit`() {
        assertFalse(isAllowedArtworkUrl("http://coverartarchive.org/release/abc/front-500"))
    }

    @Test
    fun `refuses anything that is not a web URL`() {
        assertFalse(isAllowedArtworkUrl("file:///data/data/dev.loklifay.kitsu/databases/kitsu.db"))
        assertFalse(isAllowedArtworkUrl(""))
    }
}
