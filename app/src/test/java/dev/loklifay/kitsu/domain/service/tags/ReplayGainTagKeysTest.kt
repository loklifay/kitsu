package dev.loklifay.kitsu.domain.service.tags

import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.service.ReplayGainTagReader
import dev.loklifay.kitsu.domain.service.replayGainFields
import dev.loklifay.kitsu.domain.service.tags.ReplayGainTagKeys.putReplayGain
import java.io.File
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.flac.FlacTag
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.ID3v24Frame
import org.jaudiotagger.tag.id3.ID3v24Frames
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import org.jaudiotagger.tag.id3.valuepair.TextEncoding
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Kitsu's measurement written as ReplayGain, read back the way every other path reads gains. The fixtures
 * are the tag writer's 0.2 s of silence; the gains written over are what foobar2000 and loudgain leave.
 */
class ReplayGainTagKeysTest {

    private val reader = ReplayGainTagReader()
    private val scratch = mutableListOf<File>()

    @AfterEach
    fun tearDown() {
        scratch.forEach { it.delete() }
    }

    @Test
    fun `mp3 reads back what was written`() {
        assertEquals(MEASURED, reader.read(written("mp3")))
    }

    @Test
    fun `flac reads back what was written`() {
        assertEquals(MEASURED, reader.read(written("flac")))
    }

    @Test
    fun `ogg vorbis reads back what was written`() {
        assertEquals(MEASURED, reader.read(written("ogg")))
    }

    @Test
    fun `m4a reads back what was written`() {
        assertEquals(MEASURED, reader.read(written("m4a")))
    }

    @Test
    fun `raw aac reads back what was written`() {
        assertEquals(MEASURED, reader.read(written("aac")))
    }

    @Test
    fun `wav reads back what was written`() {
        assertEquals(MEASURED, reader.read(written("wav")))
    }

    /** R128 is Q7.8 against −23 LUFS: −6.5 dB of ReplayGain is −11.5 dB there, −2944. Opus has no peaks. */
    @Test
    fun `opus gets R128 gains only`() {
        val file = fixture("opus")

        AudioTags.edit(file) { it.putReplayGain(MEASURED, opus = AudioTags.isOpus(file)) }

        val fields = replayGainFields(requireNotNull(AudioTags.read(file)))
        assertEquals("-2944", fields["R128_TRACK_GAIN"])
        assertEquals("-3008", fields["R128_ALBUM_GAIN"])
        assertNull(fields.keys.firstOrNull { it.startsWith("REPLAYGAIN", ignoreCase = true) })
        assertEquals(ReplayGainValues(trackGainDb = -6.5f, albumGainDb = -6.75f), reader.read(file))
    }

    @Test
    fun `gains another tool wrote in another case are replaced, not doubled`() {
        val file = fixture("flac")
        AudioTags.edit(file) { tag ->
            (tag as FlacTag).vorbisCommentTag.apply {
                addField(createField("replaygain_track_gain", "+1.00 dB"))
                addField(createField("replaygain_album_gain", "+2.00 dB"))
            }
        }

        AudioTags.edit(file) { it.putReplayGain(MEASURED.copy(albumGainDb = null, albumPeak = null), opus = false) }

        val names = (AudioTags.read(file) as FlacTag).vorbisCommentTag.fields.asSequence().map { it.id }.toList()
        val gains = names.filter { it.startsWith("REPLAYGAIN", ignoreCase = true) }
        assertEquals(listOf("REPLAYGAIN_TRACK_GAIN", "REPLAYGAIN_TRACK_PEAK"), gains)
        assertEquals(ReplayGainValues(trackGainDb = -6.5f, trackPeak = 0.891251f), reader.read(file))
    }

    @Test
    fun `other TXXX frames survive the rewrite`() {
        val file = fixture("mp3")
        AudioTags.edit(file) { tag ->
            tag.setField(FieldKey.TITLE, "Numb")
            (tag as AbstractID3v2Tag).addField(
                ID3v24Frame(ID3v24Frames.FRAME_ID_USER_DEFINED_INFO).apply {
                    body = FrameBodyTXXX(TextEncoding.ISO_8859_1, "CATALOGNUMBER", "WB-48186")
                },
            )
        }

        AudioTags.edit(file) { it.putReplayGain(MEASURED, opus = false) }

        val tag = requireNotNull(AudioTags.read(file))
        assertEquals("WB-48186", replayGainFields(tag)["CATALOGNUMBER"])
        assertEquals("Numb", tag.getFirst(FieldKey.TITLE))
        assertEquals(MEASURED, reader.read(file))
    }

    @Test
    fun `a gain written for ogg vorbis is a plain comment`() {
        val file = written("ogg")

        val tag = AudioTags.read(file) as VorbisCommentTag

        assertEquals("-6.50 dB", tag.getFirst("REPLAYGAIN_TRACK_GAIN"))
        assertEquals("0.891251", tag.getFirst("REPLAYGAIN_TRACK_PEAK"))
    }

    private fun written(extension: String): File {
        val file = fixture(extension)
        AudioTags.edit(file) { it.putReplayGain(MEASURED, opus = false) }
        return file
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
        val MEASURED = ReplayGainValues(-6.5f, trackPeak = 0.891251f, albumGainDb = -6.75f, albumPeak = 1f)
    }
}
