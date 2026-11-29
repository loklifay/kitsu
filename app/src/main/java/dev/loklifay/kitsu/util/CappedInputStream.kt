package dev.loklifay.kitsu.util

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/** A picked file larger than its reader takes; what it declares about its size proves nothing. */
class InputTooLargeException(limit: Long) : IOException("Input runs past $limit bytes")

/** [input] that throws [InputTooLargeException] once more than [limit] bytes have been read from it. */
class CappedInputStream(input: InputStream, private val limit: Long) : FilterInputStream(input) {
    private var count = 0L

    override fun read(): Int = super.read().also { if (it >= 0) counted(1) }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        super.read(buffer, offset, length).also { if (it > 0) counted(it.toLong()) }

    override fun skip(n: Long): Long = super.skip(n).also(::counted)

    override fun markSupported(): Boolean = false

    private fun counted(bytes: Long) {
        count += bytes
        if (count > limit) throw InputTooLargeException(limit)
    }
}

/** The whole of [this], refused past [limit] bytes. */
fun InputStream.readCapped(limit: Long): ByteArray = CappedInputStream(this, limit).readBytes()
