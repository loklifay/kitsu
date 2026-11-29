package dev.loklifay.kitsu.domain.service.tags

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentCreator
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentReader
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag

/**
 * The comment header of an Ogg Opus stream (RFC 7845), unknown to jaudiotagger 3.0.1; its [VorbisCommentTag] holds the
 * comments.
 */
internal object OggOpusTags {

    /** True when the first page of [file] opens an Opus stream, whatever the extension says. */
    fun isOpus(file: File): Boolean = try {
        file.inputStream().buffered().use { input ->
            val first = OggPage.read(DataInputStream(input)) ?: return false
            first.data.startsWith(OPUS_HEAD)
        }
    } catch (_: IOException) {
        false
    }

    fun read(file: File): VorbisCommentTag = file.inputStream().buffered().use { input ->
        parse(headers(DataInputStream(input)).commentPacket)
    }

    /**
     * Writes [source] to [target] with [tag] as its comment header; later pages are renumbered if the page count
     * changes.
     */
    fun write(source: File, target: File, tag: VorbisCommentTag) {
        DataInputStream(BufferedInputStream(source.inputStream())).use { input ->
            BufferedOutputStream(target.outputStream()).use { output ->
                val headers = headers(input)
                val packet = commentPacket(tag, trailingData(headers.commentPacket))
                val pages = paginate(packet, headers.identification)
                headers.identification.writeTo(output)
                pages.forEach { it.writeTo(output) }
                val shift = pages.size - headers.commentPages
                if (shift == 0) {
                    input.copyTo(output)
                } else {
                    renumber(input, output, headers.identification.serial, shift)
                }
            }
        }
    }

    private class Headers(val identification: OggPage, val commentPacket: ByteArray, val commentPages: Int)

    /** The identification page and comment packet; a layout other than RFC 7845's is refused, or audio could be cut. */
    private fun headers(input: DataInputStream): Headers {
        val identification = OggPage.read(input)
        ensure(identification != null) { "Empty Ogg stream" }
        ensure(identification.data.startsWith(OPUS_HEAD)) { "Not an Ogg Opus stream" }
        ensure(identification.packetEnd() == identification.lacing.lastIndex) { "OpusHead is not alone on its page" }

        val packet = ByteArrayOutputStream()
        var pages = 0
        do {
            val page = OggPage.read(input)
            ensure(page != null) { "The stream ends inside OpusTags" }
            ensure(page.serial == identification.serial) { "Multiplexed Ogg streams are not rewritten" }
            ensure(page.continued == (pages > 0)) { "OpusTags does not start its own page" }
            pages++
            packet.write(page.data)
            val end = page.packetEnd()
            ensure(end == -1 || end == page.lacing.lastIndex) { "An audio packet shares a page with OpusTags" }
        } while (end == -1)
        val bytes = packet.toByteArray()
        ensure(bytes.startsWith(OPUS_TAGS)) { "The second packet is not OpusTags" }
        return Headers(identification, bytes, pages)
    }

    /** The segment that ends the page's first packet, or -1 when the packet goes on to the next page. */
    private fun OggPage.packetEnd(): Int = lacing.indexOfFirst { it < MAX_LACING }

    private fun parse(packet: ByteArray): VorbisCommentTag =
        VorbisCommentReader().read(packet.copyOfRange(OPUS_TAGS.size, packet.size), false, null)

    /** RFC 7845 §5.2: bytes after the comments are kept when their first bit is set, and may be dropped otherwise. */
    private fun trailingData(packet: ByteArray): ByteArray {
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(OPUS_TAGS.size)
        buffer.skip(buffer.int)
        repeat(buffer.int) { buffer.skip(buffer.int) }
        if (!buffer.hasRemaining() || buffer.get(buffer.position()).toInt() and 1 == 0) return ByteArray(0)
        return packet.copyOfRange(buffer.position(), packet.size)
    }

    private fun commentPacket(tag: VorbisCommentTag, trailing: ByteArray): ByteArray {
        val comments = VorbisCommentCreator().convertMetadata(tag)
        return ByteArrayOutputStream().apply {
            write(OPUS_TAGS)
            write(comments.array(), comments.arrayOffset(), comments.limit())
            write(trailing)
        }.toByteArray()
    }

    /**
     * Lays [packet] out on pages after [identification] as libogg does:
     * 255 segments a page, granule −1 except the last (0).
     */
    private fun paginate(packet: ByteArray, identification: OggPage): List<OggPage> {
        val segments = IntArray(packet.size / MAX_LACING + 1) { index ->
            if (index < packet.size / MAX_LACING) MAX_LACING else packet.size % MAX_LACING
        }
        val pages = mutableListOf<OggPage>()
        var segment = 0
        var offset = 0
        while (segment < segments.size) {
            val lacing = segments.copyOfRange(segment, minOf(segment + MAX_SEGMENTS, segments.size))
            val length = lacing.sum()
            segment += lacing.size
            pages += OggPage(
                headerType = if (pages.isEmpty()) 0 else CONTINUED,
                granule = if (segment == segments.size) 0 else -1,
                serial = identification.serial,
                sequence = identification.sequence + 1 + pages.size,
                lacing = lacing,
                data = packet.copyOfRange(offset, offset + length),
            )
            offset += length
        }
        return pages
    }

    private fun renumber(input: DataInputStream, output: OutputStream, serial: Int, shift: Int) {
        while (true) {
            val page = OggPage.read(input) ?: return
            val renumbered = if (page.serial == serial) page.withSequence(page.sequence + shift) else page
            renumbered.writeTo(output)
        }
    }

    private fun ByteBuffer.skip(count: Int) {
        position(position() + count)
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private val OPUS_HEAD = "OpusHead".toByteArray(Charsets.US_ASCII)
    private val OPUS_TAGS = "OpusTags".toByteArray(Charsets.US_ASCII)
    private const val MAX_LACING = 255
    private const val MAX_SEGMENTS = 255
    private const val CONTINUED = 0x01
}

/** One page of an Ogg stream (RFC 3533 §6). */
internal class OggPage(
    val headerType: Int,
    val granule: Long,
    val serial: Int,
    val sequence: Int,
    val lacing: IntArray,
    val data: ByteArray,
) {
    val continued: Boolean get() = headerType and CONTINUED_PACKET != 0

    fun withSequence(sequence: Int) = OggPage(headerType, granule, serial, sequence, lacing, data)

    fun writeTo(output: OutputStream) = output.write(bytes())

    /** The page with its checksum computed over the whole of it, the checksum field zeroed. */
    private fun bytes(): ByteArray {
        val bytes = ByteBuffer.allocate(HEADER_SIZE + lacing.size + data.size).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put(CAPTURE).put(0).put(headerType.toByte()).putLong(granule).putInt(serial).putInt(sequence)
        bytes.putInt(0).put(lacing.size.toByte())
        lacing.forEach { bytes.put(it.toByte()) }
        bytes.put(data)
        bytes.putInt(CRC_OFFSET, oggCrc(bytes.array()))
        return bytes.array()
    }

    companion object {
        private val CAPTURE = "OggS".toByteArray(Charsets.US_ASCII)
        private const val HEADER_SIZE = 27
        private const val TYPE_OFFSET = 5
        private const val GRANULE_OFFSET = 6
        private const val SERIAL_OFFSET = 14
        private const val SEQUENCE_OFFSET = 18
        private const val CRC_OFFSET = 22
        private const val CONTINUED_PACKET = 0x01

        /** The next page, or null at a clean end of the stream. */
        fun read(input: DataInputStream): OggPage? {
            val first = input.read()
            if (first == -1) return null
            val header = ByteArray(HEADER_SIZE)
            header[0] = first.toByte()
            try {
                input.readFully(header, 1, HEADER_SIZE - 1)
                ensure(header.copyOfRange(0, CAPTURE.size).contentEquals(CAPTURE)) { "Lost Ogg page sync" }
                ensure(header[CAPTURE.size].toInt() == 0) { "Unknown Ogg page version" }
                val lacing = IntArray(header[HEADER_SIZE - 1].toInt() and BYTE_MASK) { input.readUnsignedByte() }
                val data = ByteArray(lacing.sum())
                input.readFully(data)
                val fields = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val page = OggPage(
                    headerType = header[TYPE_OFFSET].toInt() and BYTE_MASK,
                    granule = fields.getLong(GRANULE_OFFSET),
                    serial = fields.getInt(SERIAL_OFFSET),
                    sequence = fields.getInt(SEQUENCE_OFFSET),
                    lacing = lacing,
                    data = data,
                )
                val computed = ByteBuffer.wrap(page.bytes()).order(ByteOrder.LITTLE_ENDIAN).getInt(CRC_OFFSET)
                ensure(computed == fields.getInt(CRC_OFFSET)) { "Ogg page ${page.sequence} fails its checksum" }
                return page
            } catch (e: EOFException) {
                throw IOException("Truncated Ogg page", e)
            }
        }
    }
}

/** [require] for a malformed stream, which is an I/O failure like any other unreadable file. */
@OptIn(ExperimentalContracts::class)
private inline fun ensure(condition: Boolean, message: () -> String) {
    contract { returns() implies condition }
    if (!condition) throw IOException(message())
}

/** Ogg's CRC-32: polynomial 0x04C11DB7, no reflection, initial value and final XOR both zero. */
internal fun oggCrc(bytes: ByteArray): Int {
    var crc = 0
    for (byte in bytes) {
        crc = (crc shl Byte.SIZE_BITS) xor OGG_CRC_TABLE[((crc ushr CRC_TOP_SHIFT) xor byte.toInt()) and BYTE_MASK]
    }
    return crc
}

private const val BYTE_MASK = 0xFF
private const val CRC_TOP_SHIFT = 24
private const val OGG_CRC_POLYNOMIAL = 0x04C11DB7

private val OGG_CRC_TABLE = IntArray(BYTE_MASK + 1) { index ->
    var value = index shl CRC_TOP_SHIFT
    repeat(Byte.SIZE_BITS) { value = if (value < 0) (value shl 1) xor OGG_CRC_POLYNOMIAL else value shl 1 }
    value
}
