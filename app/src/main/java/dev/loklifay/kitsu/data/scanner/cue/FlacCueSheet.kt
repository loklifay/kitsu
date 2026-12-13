package dev.loklifay.kitsu.data.scanner.cue

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * The cue sheet a FLAC image carries: the `CUESHEET` Vorbis comment (has titles), else the format's own
 * CUESHEET block (offsets only). Reads metadata blocks only, skipping a cover however large.
 */
fun readEmbeddedCueSheet(file: File): CueSheet? = readFlacMetadata(file)?.sheet

/**
 * The embedded sheet as text an edit can start from; a sheet built from the CUESHEET block naming [file]
 * only when every index lies on a CD frame, since `mm:ss:ff` could not say anything finer.
 */
fun readEmbeddedCueSheetText(file: File): String? {
    val metadata = readFlacMetadata(file) ?: return null
    return metadata.commentText ?: metadata.blockText(file.name)
}

private fun readFlacMetadata(file: File): FlacMetadata? = try {
    RandomAccessFile(file, "r").use { input -> FlacMetadata(input).takeIf { it.read() != null } }
} catch (_: IOException) {
    null
} catch (_: BufferUnderflowException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

/** One audio track of the CUESHEET block: its index numbers and their offsets in samples. */
private class BlockTrack(val number: Int, val indices: List<Pair<Int, Long>>)

private class FlacMetadata(private val input: RandomAccessFile) {
    private var sampleRate = 0
    private var commentSheet: CueSheet? = null
    private var blockSheet: CueSheet? = null
    private val blockTracks = mutableListOf<BlockTrack>()

    var commentText: String? = null
        private set

    val sheet: CueSheet? get() = commentSheet ?: blockSheet

    fun blockText(fileName: String): String? {
        if (blockTracks.isEmpty() || sampleRate <= 0) return null
        val lines = mutableListOf("FILE \"${fileName.replace('"', '\'')}\" WAVE")
        for (track in blockTracks) {
            lines += String.format(Locale.ROOT, "  TRACK %02d AUDIO", track.number)
            for ((number, sample) in track.indices) {
                if (sample * CD_FRAMES_PER_SECOND % sampleRate != 0L) return null
                val time = formatCueTime(sample * CD_FRAMES_PER_SECOND / sampleRate)
                lines += String.format(Locale.ROOT, "    INDEX %02d %s", number, time)
            }
        }
        return lines.joinToString(CRLF, postfix = CRLF)
    }

    fun read(): CueSheet? {
        skipId3()
        if (readBytes(MARKER.size).contentEquals(MARKER).not()) return null
        do {
            val header = input.readUnsignedByte()
            val length = readUnsigned24()
            val start = input.filePointer
            when (header and BLOCK_TYPE_MASK) {
                STREAMINFO -> sampleRate = streamInfoSampleRate(readBytes(length))

                VORBIS_COMMENT -> {
                    commentText = cueSheetComment(readBytes(length))
                    commentSheet = commentText?.let(::parseCueSheetAsWritten)
                }

                CUESHEET -> blockSheet = cueSheetBlock(ByteBuffer.wrap(readBytes(length)))
            }
            input.seek(start + length)
        } while (header and LAST_BLOCK_FLAG == 0)
        return commentSheet ?: blockSheet
    }

    /** A tagger may put an ID3v2 tag in front of the stream; its size is four 7-bit bytes. */
    private fun skipId3() {
        val head = readBytes(ID3_HEADER_SIZE)
        if (head.copyOf(ID3_MARKER.size).contentEquals(ID3_MARKER)) {
            val size = (ID3_SIZE_OFFSET until ID3_HEADER_SIZE).fold(0) { total, i ->
                (total shl SYNCSAFE_BITS) or (head[i].toInt() and SYNCSAFE_MASK)
            }
            input.seek((ID3_HEADER_SIZE + size).toLong())
        } else {
            input.seek(0)
        }
    }

    /** The top 20 bits of the four bytes at [STREAMINFO_RATE_OFFSET]. */
    private fun streamInfoSampleRate(block: ByteArray): Int {
        if (block.size < STREAMINFO_RATE_OFFSET + Int.SIZE_BYTES) return 0
        return ByteBuffer.wrap(block).getInt(STREAMINFO_RATE_OFFSET) ushr SAMPLE_RATE_SHIFT
    }

    private fun cueSheetComment(block: ByteArray): String? {
        val buffer = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN)
        val vendorLength = buffer.int
        buffer.position(buffer.position() + vendorLength)
        repeat(buffer.int) {
            val length = buffer.int
            if (length < 0 || length > buffer.remaining()) return null
            val comment = String(block, buffer.position(), length, Charsets.UTF_8)
            buffer.position(buffer.position() + length)
            if (comment.startsWith(CUESHEET_FIELD, ignoreCase = true)) return comment.substring(CUESHEET_FIELD.length)
        }
        return null
    }

    /** Offsets are in samples at the stream's rate; the lead-out track only closes the last one. */
    private fun cueSheetBlock(buffer: ByteBuffer): CueSheet? {
        if (sampleRate <= 0) return null
        buffer.position(CUESHEET_TRACKS_OFFSET)
        val tracks = mutableListOf<CueTrack>()
        repeat(buffer.unsignedByte()) {
            val offset = buffer.long
            val number = buffer.unsignedByte()
            buffer.position(buffer.position() + TRACK_ISRC_SIZE)
            val audio = buffer.unsignedByte() and NON_AUDIO_FLAG == 0
            buffer.position(buffer.position() + TRACK_RESERVED_SIZE)
            val indices = List(buffer.unsignedByte()) {
                val indexOffset = buffer.long
                val indexNumber = buffer.unsignedByte()
                buffer.position(buffer.position() + INDEX_RESERVED_SIZE)
                indexNumber to offset + indexOffset
            }
            val startSample = indices.firstOrNull { it.first == 1 }?.second
            if (audio && number in 1..MAX_CD_TRACK && startSample != null) {
                tracks += CueTrack(number, null, null, microsOf(startSample, sampleRate.toLong()), emptyMap())
                blockTracks += BlockTrack(number, indices)
            }
        }
        if (tracks.isEmpty()) return null
        return CueSheet(title = null, performer = null, remarks = emptyMap(), files = listOf(CueFile("", tracks)))
    }

    private fun readUnsigned24(): Int = (input.readUnsignedShort() shl Byte.SIZE_BITS) or input.readUnsignedByte()

    private fun ByteBuffer.unsignedByte(): Int = get().toInt() and BYTE_MASK

    private fun readBytes(count: Int): ByteArray = ByteArray(count).also(input::readFully)

    private companion object {
        val MARKER = "fLaC".toByteArray(Charsets.US_ASCII)
        val ID3_MARKER = "ID3".toByteArray(Charsets.US_ASCII)
        const val CUESHEET_FIELD = "CUESHEET="
        const val LAST_BLOCK_FLAG = 0x80
        const val BLOCK_TYPE_MASK = 0x7F
        const val STREAMINFO = 0
        const val VORBIS_COMMENT = 4
        const val CUESHEET = 5
        const val STREAMINFO_RATE_OFFSET = 10
        const val SAMPLE_RATE_SHIFT = 12
        const val BYTE_MASK = 0xFF
        const val ID3_HEADER_SIZE = 10
        const val ID3_SIZE_OFFSET = 6
        const val SYNCSAFE_BITS = 7
        const val SYNCSAFE_MASK = 0x7F

        /** Catalog number (128), lead-in samples (8), CD flag and reserved bits (1 + 258). */
        const val CUESHEET_TRACKS_OFFSET = 128 + 8 + 1 + 258
        const val TRACK_ISRC_SIZE = 12
        const val TRACK_RESERVED_SIZE = 13
        const val INDEX_RESERVED_SIZE = 3
        const val NON_AUDIO_FLAG = 0x80
        const val MAX_CD_TRACK = 99
        const val CD_FRAMES_PER_SECOND = 75L

        /** How EAC and foobar2000 end the lines of a sheet they write. */
        const val CRLF = "\r\n"
    }
}
