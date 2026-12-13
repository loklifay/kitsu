package dev.loklifay.kitsu.util

import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream

class OutputTooLargeException(limit: Long) : IOException("Output runs past $limit bytes")

/** Throws [OutputTooLargeException] on the write that would pass [limit] bytes. */
class CappedOutputStream(output: OutputStream, private val limit: Long) : FilterOutputStream(output) {
    private var count = 0L

    override fun write(b: Int) {
        reserve(1)
        out.write(b)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        reserve(len)
        out.write(b, off, len)
    }

    private fun reserve(bytes: Int) {
        if (count + bytes > limit) throw OutputTooLargeException(limit)
        count += bytes
    }
}
