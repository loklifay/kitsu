package dev.loklifay.kitsu.util

import java.io.ByteArrayOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class CappedOutputStreamTest {

    private val written = ByteArrayOutputStream()

    @Test
    fun `exactly the cap goes through, in blocks and in single bytes alike`() {
        CappedOutputStream(written, 8).run {
            write("playlis".toByteArray())
            write('t'.code)
        }

        assertEquals("playlist", written.toString())
    }

    @Test
    fun `the write that would pass the cap is refused whole`() {
        val capped = CappedOutputStream(written, 8).apply { write("playlis".toByteArray()) }

        assertThrows(OutputTooLargeException::class.java) { capped.write("ts".toByteArray()) }
        assertEquals("playlis", written.toString())
    }
}
