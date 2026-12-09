package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import java.io.File
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.flac.FlacTag
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.ID3v24Frame
import org.jaudiotagger.tag.id3.ID3v24Frames
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import org.jaudiotagger.tag.id3.valuepair.TextEncoding
import org.jaudiotagger.tag.mp4.Mp4Tag
import org.jaudiotagger.tag.mp4.field.Mp4TagReverseDnsField
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Each container keeps ReplayGain elsewhere (ID3 TXXX, Vorbis comment, MP4 reverse-DNS atom), as foobar2000 does. */
class ReplayGainTagReaderTest {

    private val reader = ReplayGainTagReader()
    private val scratch = mutableListOf<File>()
    private val expected =
        ReplayGainValues(trackGainDb = -7.5f, trackPeak = 0.98f, albumGainDb = -6.25f, albumPeak = 1f)

    @AfterEach
    fun tearDown() {
        scratch.forEach { it.delete() }
    }

    @Test
    fun `mp3 gains come from TXXX frames`() {
        assertEquals(expected, reader.read(tagged("mp3")))
    }

    @Test
    fun `flac gains come from the Vorbis comments`() {
        assertEquals(expected, reader.read(tagged("flac")))
    }

    @Test
    fun `ogg gains come from the Vorbis comments`() {
        assertEquals(expected, reader.read(tagged("ogg")))
    }

    @Test
    fun `m4a gains come from the iTunes reverse-DNS atoms`() {
        assertEquals(expected, reader.read(tagged("m4a")))
    }

    @Test
    fun `raw aac gains come from TXXX frames of its ID3 tag`() {
        assertEquals(expected, reader.read(tagged("aac")))
    }

    /** Encoded with `R128_TRACK_GAIN=-512`: −2 dB in Q7.8, +3 dB once moved to ReplayGain's −18 LUFS. */
    @Test
    fun `opus gains come from its R128 comments`() {
        assertEquals(3f, reader.read(fixture("opus")).trackGainDb)
    }

    @Test
    fun `a file without gains reads as none`() {
        assertEquals(ReplayGainValues.NONE, reader.read(fixture("flac")))
    }

    @Test
    fun `a file that is not audio reads as none`() {
        val junk = File.createTempFile("kitsu-junk", ".mp3").also {
            it.writeText("not audio")
            scratch += it
        }

        assertEquals(ReplayGainValues.NONE, reader.read(junk))
    }

    private fun tagged(extension: String): File {
        val file = fixture(extension)
        AudioTags.edit(file) { tag -> VALUES.forEach { (name, value) -> tag.putReplayGain(name, value) } }
        return file
    }

    private fun Tag.putReplayGain(name: String, value: String) {
        when (this) {
            is AbstractID3v2Tag -> {
                val frame = ID3v24Frame(ID3v24Frames.FRAME_ID_USER_DEFINED_INFO)
                frame.body = FrameBodyTXXX(TextEncoding.ISO_8859_1, name, value)
                addField(frame)
            }

            is FlacTag -> vorbisCommentTag.addField(vorbisCommentTag.createField(name, value))

            is VorbisCommentTag -> addField(createField(name, value))

            is Mp4Tag -> {
                val atom = name.lowercase()
                addField(Mp4TagReverseDnsField("----:com.apple.iTunes:$atom", "com.apple.iTunes", atom, value))
            }

            else -> error("Unexpected tag ${this::class}")
        }
    }

    private fun fixture(extension: String): File {
        val source = requireNotNull(javaClass.getResourceAsStream("/tagfixtures/silence.$extension")) {
            "missing fixture for .$extension"
        }
        val copy = File.createTempFile("kitsu-fixture", ".$extension").also { scratch += it }
        source.use { input -> copy.outputStream().use(input::copyTo) }
        return copy
    }

    private companion object {
        val VALUES = listOf(
            "REPLAYGAIN_TRACK_GAIN" to "-7.50 dB",
            "REPLAYGAIN_TRACK_PEAK" to "0.980000",
            "REPLAYGAIN_ALBUM_GAIN" to "-6.25 dB",
            "REPLAYGAIN_ALBUM_PEAK" to "1.000000",
        )
    }
}
