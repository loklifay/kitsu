package dev.loklifay.kitsu.util

import java.io.InputStream
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/** A picked file's declared size proves nothing, so the cap counts what was actually read. */
class CappedInputStreamTest {

    @Test
    fun `a stream within the cap is read whole`() {
        assertArrayEquals("playlist".toByteArray(), "playlist".byteInputStream().readCapped(8))
    }

    @Test
    fun `a stream past the cap is refused even when it never says how long it is`() {
        val endless = object : InputStream() {
            override fun read(): Int = 'x'.code
        }

        assertThrows(InputTooLargeException::class.java) { endless.readCapped(LIMIT) }
    }

    private companion object {
        const val LIMIT = 64 * 1024L
    }
}
