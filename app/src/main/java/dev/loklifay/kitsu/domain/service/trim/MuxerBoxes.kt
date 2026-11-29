package dev.loklifay.kitsu.domain.service.trim

import java.io.File
import java.io.RandomAccessFile

/**
 * MediaMuxer's `moov` boxes that jaudiotagger 3.0.1 cannot tag: a QuickTime-style `meta` (read as an ISO full box,
 * fails on a zero type) and a vendor `udta` without `meta` (miscounts the file). Neither holds track data; both are
 * cut.
 */
internal object MuxerBoxes {

    /**
     * True when anything was removed. Only while every `mdat` precedes `moov`, as the muxer writes it:
     * the chunk offsets point into `mdat`, and nothing before the cut moves.
     */
    fun strip(file: File): Boolean = RandomAccessFile(file, "rw").use { raf ->
        val topLevel = children(raf, 0, raf.length())
        val moov = topLevel.firstOrNull { it.type == MOOV } ?: return false
        if (topLevel.any { it.type == MDAT && it.start > moov.start }) return false
        if (moov.bodyStart - moov.start != HEADER_SIZE) return false
        val doomed = children(raf, moov.bodyStart, moov.end).filter { box ->
            when (box.type) {
                META -> box.end - box.bodyStart >= HEADER_SIZE && typeAt(raf, box.bodyStart + SIZE_FIELD) == HDLR
                UDTA -> children(raf, box.bodyStart, box.end).none { it.type == META }
                else -> false
            }
        }
        if (doomed.isEmpty()) return false
        // From the back, so each cut leaves the offsets of the ones still to come alone.
        doomed.sortedByDescending { it.start }.forEach { box -> cut(raf, box) }
        val removed = doomed.sumOf { it.end - it.start }
        raf.seek(moov.start)
        raf.writeInt((moov.end - moov.start - removed).toInt())
        true
    }

    private fun cut(raf: RandomAccessFile, box: Box) {
        val tail = ByteArray((raf.length() - box.end).toInt())
        raf.seek(box.end)
        raf.readFully(tail)
        raf.seek(box.start)
        raf.write(tail)
        raf.setLength(raf.length() - (box.end - box.start))
    }

    /** The top-level boxes and the children of `moov`, for a log line about a file that will not take tags. */
    fun layout(file: File): String = RandomAccessFile(file, "r").use { raf ->
        children(raf, 0, raf.length()).joinToString(" ") { box ->
            val inner = if (box.type == MOOV) {
                children(raf, box.bodyStart, box.end).joinToString(",", "[", "]") { it.type }
            } else {
                ""
            }
            "${box.type}@${box.start}+${box.end - box.start}$inner"
        }
    }

    private class Box(val type: String, val start: Long, val bodyStart: Long, val end: Long)

    private fun children(raf: RandomAccessFile, from: Long, to: Long): List<Box> {
        val boxes = mutableListOf<Box>()
        var offset = from
        while (offset + HEADER_SIZE <= to) {
            raf.seek(offset)
            val size32 = raf.readInt().toLong() and UINT_MASK
            val type = typeAt(raf, offset + SIZE_FIELD)
            val (size, header) = when (size32) {
                0L -> (to - offset) to HEADER_SIZE
                1L -> raf.readLong() to LARGE_HEADER_SIZE
                else -> size32 to HEADER_SIZE
            }
            if (size < header || offset + size > to) break
            boxes += Box(type, offset, offset + header, offset + size)
            offset += size
        }
        return boxes
    }

    private fun typeAt(raf: RandomAccessFile, position: Long): String {
        raf.seek(position)
        val bytes = ByteArray(SIZE_FIELD.toInt())
        raf.readFully(bytes)
        return String(bytes, Charsets.ISO_8859_1)
    }

    private const val MOOV = "moov"
    private const val META = "meta"
    private const val HDLR = "hdlr"
    private const val MDAT = "mdat"
    private const val UDTA = "udta"
    private const val SIZE_FIELD = 4L
    private const val HEADER_SIZE = 8L
    private const val LARGE_HEADER_SIZE = 16L
    private const val UINT_MASK = 0xFFFF_FFFFL
}
