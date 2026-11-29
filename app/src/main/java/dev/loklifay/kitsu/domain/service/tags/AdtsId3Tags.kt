package dev.loklifay.kitsu.domain.service.tags

import dev.loklifay.kitsu.domain.service.trim.AdtsCutter
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.Channels
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.ID3v22Tag
import org.jaudiotagger.tag.id3.ID3v23Tag
import org.jaudiotagger.tag.id3.ID3v24Tag

/** ID3v2 at the head of a raw ADTS stream (`.aac`); `AACExtractor` skips it, so MediaStore never sees these tags. */
internal object AdtsId3Tags {

    /** The tag at the head of [file], or null when the stream starts straight with audio. */
    fun read(file: File): AbstractID3v2Tag? = RandomAccessFile(file, "r").use { input ->
        val size = tagSizeAt(input, 0).takeIf { it > 0 } ?: return null
        val bytes = ByteArray(size)
        input.seek(0)
        input.readFully(bytes)
        parse(bytes)
    }

    /** The tag of [file] as ID3v2.4, which is what [write] puts back. */
    fun readForEdit(file: File): ID3v24Tag = when (val tag = read(file)) {
        null -> ID3v24Tag()
        is ID3v24Tag -> tag
        else -> ID3v24Tag(tag)
    }

    /**
     * Writes [source] to [target] with [tag] as its one ID3v2.4 tag; refused unless the audio starts with an ADTS
     * frame.
     */
    fun write(source: File, target: File, tag: ID3v24Tag) {
        RandomAccessFile(source, "r").use { input ->
            val audioStart = audioStart(input)
            val head = ByteArray(minOf(MAX_ADTS_FRAME, input.length() - audioStart).toInt())
            input.seek(audioStart)
            input.readFully(head)
            if (AdtsCutter.frameAt(head, 0) == null) throw IOException("${source.name} is not an ADTS stream")
            target.outputStream().use { output ->
                tag.write(Channels.newChannel(output), 0)
                input.seek(audioStart)
                Channels.newInputStream(input.channel).copyTo(output)
            }
        }
    }

    private fun parse(bytes: ByteArray): AbstractID3v2Tag {
        val buffer = ByteBuffer.wrap(bytes)
        return when (bytes[VERSION_OFFSET]) {
            ID3v22Tag.MAJOR_VERSION -> ID3v22Tag(buffer, "")
            ID3v23Tag.MAJOR_VERSION -> ID3v23Tag(buffer, "")
            else -> ID3v24Tag(buffer, "")
        }
    }

    /** Past every ID3v2 tag at the head: a stream retagged by tools that prepend may carry several. */
    private fun audioStart(input: RandomAccessFile): Long {
        var position = 0L
        while (true) position += tagSizeAt(input, position).takeIf { it > 0 } ?: return position
    }

    private fun tagSizeAt(input: RandomAccessFile, position: Long): Int {
        val header = ByteArray(minOf(ID3_HEADER_SIZE.toLong(), input.length() - position).toInt())
        input.seek(position)
        input.readFully(header)
        return id3v2Size(header.size) { header[it].toInt() and BYTE_MASK }
    }

    private const val VERSION_OFFSET = 3
    private const val MAX_ADTS_FRAME = 8191L
    private const val BYTE_MASK = 0xFF
}

/**
 * The whole size of the ID3v2 tag whose first [available] bytes [byteAt] reads, footer included, or 0
 * when they do not start one. The size is synchsafe: seven bits a byte.
 */
internal fun id3v2Size(available: Int, byteAt: (Int) -> Int): Int {
    if (available < ID3_HEADER_SIZE || ID3_MAGIC.indices.any { byteAt(it) != ID3_MAGIC[it].code }) return 0
    if (byteAt(ID3_MAGIC.length) !in ID3_MAJOR_VERSIONS) return 0
    val body = (ID3_SIZE_OFFSET until ID3_HEADER_SIZE).fold(0) { size, index ->
        (size shl SYNCHSAFE_BITS) or (byteAt(index) and SYNCHSAFE_MASK)
    }
    val footer = if (byteAt(ID3_FLAGS_OFFSET) and ID3_FOOTER_FLAG != 0) ID3_HEADER_SIZE else 0
    return ID3_HEADER_SIZE + body + footer
}

private const val ID3_MAGIC = "ID3"
private const val ID3_HEADER_SIZE = 10
private const val ID3_FLAGS_OFFSET = 5
private const val ID3_SIZE_OFFSET = 6
private const val ID3_FOOTER_FLAG = 0x10
private const val SYNCHSAFE_BITS = 7
private const val SYNCHSAFE_MASK = 0x7F
private val ID3_MAJOR_VERSIONS = 2..4
