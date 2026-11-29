package dev.loklifay.kitsu.domain.service

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The cached waveform is drawn under the seek bar, so a stale one is a visibly wrong track. The
 * path alone is not an identity: re-encoding a file in place would keep serving the old peaks.
 */
class WaveformCacheKeyTest {

    @Test
    fun `the same file keeps its key across calls`(@TempDir dir: File) {
        val file = File(dir, "track.mp3").apply { writeText("audio bytes") }

        assertEquals(WaveformCacheService.cacheKey(file), WaveformCacheService.cacheKey(file))
    }

    @Test
    fun `a key is a hex digest, so it is safe as a file name`(@TempDir dir: File) {
        val key = WaveformCacheService.cacheKey(File(dir, "тр эк.mp3").apply { writeText("bytes") })

        assertEquals(MD5_HEX_LENGTH, key.length)
        assertTrue(key.all { it in "0123456789abcdef" })
    }

    @Test
    fun `re-encoding a file in place invalidates its key`(@TempDir dir: File) {
        val file = File(dir, "track.mp3").apply { writeText("audio bytes") }
        val before = WaveformCacheService.cacheKey(file)

        file.writeText("re-encoded audio bytes")

        assertNotEquals(before, WaveformCacheService.cacheKey(file))
    }

    @Test
    fun `a rewrite of the same length is caught by the modification time`(@TempDir dir: File) {
        val file = File(dir, "track.mp3").apply { writeText("aaaa") }
        val before = WaveformCacheService.cacheKey(file)

        file.writeText("bbbb")
        file.setLastModified(file.lastModified() + MINUTE_MS)

        assertNotEquals(before, WaveformCacheService.cacheKey(file))
    }

    @Test
    fun `two copies of the same bytes do not share a key`(@TempDir dir: File) {
        val first = File(dir, "a.mp3").apply { writeText("audio bytes") }
        val second = File(dir, "b.mp3").apply {
            writeText("audio bytes")
            setLastModified(first.lastModified())
        }

        assertNotEquals(WaveformCacheService.cacheKey(first), WaveformCacheService.cacheKey(second))
    }

    @Test
    fun `a missing file has a key rather than a crash`(@TempDir dir: File) {
        assertEquals(MD5_HEX_LENGTH, WaveformCacheService.cacheKey(File(dir, "gone.mp3")).length)
    }
}

private const val MD5_HEX_LENGTH = 32
private const val MINUTE_MS = 60_000L
