package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** One play in the web client is several stream requests; only the one that starts it counts. */
class WifiPlayCountTest {

    @Test
    fun `a request from the first byte starts a play`() {
        assertTrue(WifiTransferService.isPlaybackStart(null))
        assertTrue(WifiTransferService.isPlaybackStart("bytes=0-"))
        assertTrue(WifiTransferService.isPlaybackStart("bytes=0-5242879"))
    }

    @Test
    fun `a seek and a Safari probe do not`() {
        assertFalse(WifiTransferService.isPlaybackStart("bytes=1048576-"))
        assertFalse(WifiTransferService.isPlaybackStart("bytes=0-1"))
    }
}
