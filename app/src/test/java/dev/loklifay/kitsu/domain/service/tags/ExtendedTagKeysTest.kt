package dev.loklifay.kitsu.domain.service.tags

import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import java.io.File
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * MusicBrainz ids as Picard writes them: ID3 UFID, "/"-joined ID3v2.3 TXXX, repeated Vorbis comments.
 * The fixtures are the tag writer's 0.2 s of silence.
 */
class ExtendedTagKeysTest {

    private val scratch = mutableListOf<File>()

    @AfterEach
    fun tearDown() {
        scratch.forEach { it.delete() }
    }

    @Test
    fun `an mp3 gives its recording from UFID and every artist of a joined TXXX`() {
        val file = tagged("mp3") { tag ->
            tag.setField(FieldKey.MUSICBRAINZ_TRACK_ID, RECORDING)
            tag.setField(FieldKey.MUSICBRAINZ_RELEASEID, RELEASE)
            tag.setField(FieldKey.MUSICBRAINZ_ARTISTID, "$ARTIST/$GUEST")
        }

        val ids = ExtendedTagKeys.read(requireNotNull(AudioTags.read(file))).musicBrainz

        assertEquals(
            MusicBrainzIds(recordingId = RECORDING, releaseId = RELEASE, artistIds = listOf(ARTIST, GUEST)),
            ids,
        )
    }

    @Test
    fun `a flac gives every artist of a repeated comment, in order`() {
        val file = tagged("flac") { tag ->
            tag.setField(FieldKey.MUSICBRAINZ_RELEASE_GROUP_ID, GROUP)
            tag.addField(FieldKey.MUSICBRAINZ_ARTISTID, ARTIST)
            tag.addField(FieldKey.MUSICBRAINZ_ARTISTID, GUEST)
        }

        val ids = ExtendedTagKeys.read(requireNotNull(AudioTags.read(file))).musicBrainz

        assertEquals(MusicBrainzIds(releaseGroupId = GROUP, artistIds = listOf(ARTIST, GUEST)), ids)
    }

    @Test
    fun `a value that is no MusicBrainz id is not taken for one, and case does not matter`() {
        val file = tagged("m4a") { tag ->
            tag.setField(FieldKey.MUSICBRAINZ_RELEASEID, "not an id")
            tag.setField(FieldKey.MUSICBRAINZ_TRACK_ID, RECORDING.uppercase())
        }

        val ids = ExtendedTagKeys.read(requireNotNull(AudioTags.read(file))).musicBrainz

        assertEquals(MusicBrainzIds(recordingId = RECORDING), ids)
    }

    @Test
    fun `a flac's DATE gives the year MediaStore leaves empty`() {
        val file = tagged("flac") { tag -> tag.setField(FieldKey.YEAR, "2023-05-01") }

        assertEquals(2023, ExtendedTagKeys.read(requireNotNull(AudioTags.read(file))).year)
    }

    private fun tagged(extension: String, write: (org.jaudiotagger.tag.Tag) -> Unit): File {
        val source = requireNotNull(javaClass.getResourceAsStream("/tagfixtures/silence.$extension"))
        val copy = File.createTempFile("kitsu-fixture", ".$extension").also { scratch += it }
        source.use { input -> copy.outputStream().use(input::copyTo) }
        val audio = AudioFileIO.read(copy)
        write(audio.tagOrCreateAndSetDefault)
        AudioFileIO.write(audio)
        return copy
    }

    private companion object {
        const val RECORDING = "b1c2f6d9-1f6d-4b6a-9b0c-6a1e8c1d4e7f"
        const val RELEASE = "0f3c1a9e-5d2b-4c8a-8e7f-2b9d6c4a1e3b"
        const val GROUP = "7d6c5b4a-3e2f-4a1b-9c8d-7e6f5a4b3c2d"
        const val ARTIST = "4e1a2b3c-6d7e-4f80-9a1b-2c3d4e5f6a7b"
        const val GUEST = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"
    }
}
