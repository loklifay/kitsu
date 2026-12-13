package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.scanner.cue.readEmbeddedCueSheetText
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.service.replace.FileReplacer
import dev.loklifay.kitsu.domain.service.replace.ReplaceJournal
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.domain.service.tags.ExtendedTagKeys
import dev.loklifay.kitsu.domain.service.tags.OggPage
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.flac.FlacTag
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Only the direct-write path is tested; the scoped-storage detour needs a ContentResolver and is a device check. */
class FileTagWriterTest {

    private val workDir = Files.createTempDirectory("kitsu-tags").toFile()
    private val writer = FileTagWriter(FileReplacer(workDir, null, ReplaceJournal(File(workDir, "journal"))))
    private val scratch = mutableListOf<File>()

    @AfterEach
    fun tearDown() {
        scratch.forEach { it.delete() }
        workDir.deleteRecursively()
    }

    @Test
    fun `mp3 keeps every written field`() = runTest {
        assertRoundTrips("mp3")
    }

    @Test
    fun `flac keeps every written field`() = runTest {
        assertRoundTrips("flac")
    }

    @Test
    fun `m4a keeps every written field`() = runTest {
        assertRoundTrips("m4a")
    }

    @Test
    fun `ogg keeps every written field`() = runTest {
        assertRoundTrips("ogg")
    }

    @Test
    fun `opus keeps every written field`() = runTest {
        assertRoundTrips("opus")
    }

    @Test
    fun `raw aac keeps every written field`() = runTest {
        assertRoundTrips("aac")
    }

    @Test
    fun `an ogg file holding opus is written as opus`() = runTest {
        val file = fixture("opus", extensionOnDisk = "ogg")

        val result = writer.write(file.path, null, TrackMetadataUpdate(title = "Nightcall"))

        assertInstanceOf(FileTagWriteResult.Written::class.java, result)
        assertEquals("Nightcall", AudioTags.read(file)?.getFirst(FieldKey.TITLE))
    }

    /** The fixture carries an R128 gain and the encoder's vendor string; an edit must not drop either. */
    @Test
    fun `an opus edit keeps the comments it did not touch`() = runTest {
        val file = fixture("opus")

        writer.write(file.path, null, TrackMetadataUpdate(title = "Nightcall"))

        val tag = AudioTags.read(file) as VorbisCommentTag
        assertEquals("-512", tag.getFirst("R128_TRACK_GAIN"))
        assertTrue(tag.vendor.startsWith("Lavf")) { "vendor became ${tag.vendor}" }
    }

    /**
     * A cover bigger than one Ogg page (65 025 bytes) spreads the comment header over several, so every
     * audio page after it is renumbered, and back again when the cover goes.
     */
    @Test
    fun `opus audio pages survive a comment header that grows and shrinks by pages`() = runTest {
        val file = fixture("opus")
        val audio = audioPagesOf(file)

        writer.write(file.path, null, TrackMetadataUpdate(title = "Nightcall"), LARGE_COVER)

        assertArrayEquals(LARGE_COVER, AudioTags.read(file)?.firstArtwork?.binaryData)
        assertAudioPagesEqual(audio, file)

        writer.write(file.path, null, TrackMetadataUpdate(), removeArtwork = true)

        assertEquals(null, AudioTags.read(file)?.firstArtwork)
        assertAudioPagesEqual(audio, file)
    }

    @Test
    fun `an aac tag written by another tool is read and replaced, and the audio is left as it was`() = runTest {
        val file = fixture("aac", resource = "silence-id3")
        val audio = fixture("aac").readBytes()
        assertEquals("Тишина", AudioTags.read(file)?.getFirst(FieldKey.TITLE))

        writer.write(file.path, null, TrackMetadataUpdate(title = "Nightcall"))

        val tag = AudioTags.read(file)
        assertEquals("Nightcall", tag?.getFirst(FieldKey.TITLE))
        assertEquals("ffmpeg", tag?.getFirst(FieldKey.ARTIST))
        val bytes = file.readBytes()
        assertArrayEquals(audio, bytes.copyOfRange(bytes.size - audio.size, bytes.size))
        assertEquals(1, Regex("ID3").findAll(String(bytes, Charsets.ISO_8859_1)).count())
    }

    @Test
    fun `a stream that is not ADTS is not given an ID3 tag`() = runTest {
        val fake = File.createTempFile("kitsu-fixture", ".aac").also { scratch += it }
        fake.writeText("this is not an aac stream")

        val result = writer.write(fake.path, null, TrackMetadataUpdate(title = "Nightcall"))

        assertInstanceOf(FileTagWriteResult.Failed::class.java, result)
        assertEquals("this is not an aac stream", fake.readText())
    }

    @Test
    fun `a blank value clears the tag instead of writing an empty one`() = runTest {
        val file = fixture("mp3")
        writer.write(file.path, null, TrackMetadataUpdate(title = "Nightcall", genre = "Synthwave"))

        writer.write(file.path, null, TrackMetadataUpdate(genre = ""))

        val tag = AudioFileIO.read(file).tag
        assertEquals("Nightcall", tag.getFirst(FieldKey.TITLE))
        assertEquals("", tag.getFirst(FieldKey.GENRE))
    }

    @Test
    fun `every container keeps the extended tags and reads them back as written`() = runTest {
        listOf("mp3", "flac", "m4a", "ogg", "opus", "aac").forEach { extension ->
            val file = fixture(extension)

            val result = writer.write(file.path, null, TrackMetadataUpdate(extended = EXTENDED_UPDATE))

            assertInstanceOf(FileTagWriteResult.Written::class.java, result, extension)
            assertEquals(EXTENDED, ExtendedTagKeys.read(requireNotNull(AudioTags.read(file))).tags, extension)
        }
    }

    /** jaudiotagger would call the name MOVEMENT, which is where Picard and Mp3tag keep the number. */
    @Test
    fun `a movement goes into Vorbis comments under the names Picard and Mp3tag use`() = runTest {
        val file = fixture("flac")

        writer.write(file.path, null, TrackMetadataUpdate(extended = EXTENDED_UPDATE))

        val comments = (AudioFileIO.read(file).tag as FlacTag).vorbisCommentTag
        assertEquals("Andante", comments.getFirst("MOVEMENTNAME"))
        assertEquals("2", comments.getFirst("MOVEMENT"))
        assertEquals("4", comments.getFirst("MOVEMENTTOTAL"))
    }

    @Test
    fun `a blank extended tag is removed from the file`() = runTest {
        listOf("mp3", "flac", "m4a").forEach { extension ->
            val file = fixture(extension)
            writer.write(file.path, null, TrackMetadataUpdate(extended = EXTENDED_UPDATE))

            writer.write(
                file.path,
                null,
                TrackMetadataUpdate(extended = mapOf(ExtendedTag.COMPOSER to "", ExtendedTag.MOVEMENT to "")),
            )

            val tags = ExtendedTagKeys.read(requireNotNull(AudioTags.read(file))).tags
            assertEquals(EXTENDED.copy(composer = null, movement = null), tags, extension)
        }
    }

    @Test
    fun `MusicBrainz ids from auto-tag go into every container and read back, other ids left alone`() = runTest {
        val ids = MusicBrainzIds(
            recordingId = "b1c2f6d9-1f6d-4b6a-9b0c-6a1e8c1d4e7f",
            releaseId = "0f3c1a9e-5d2b-4c8a-8e7f-2b9d6c4a1e3b",
            artistIds = listOf("4e1a2b3c-6d7e-4f80-9a1b-2c3d4e5f6a7b", "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"),
        )
        listOf("mp3", "flac", "m4a", "opus").forEach { extension ->
            val file = fixture(extension)
            val group = "7d6c5b4a-3e2f-4a1b-9c8d-7e6f5a4b3c2d"
            writer.write(file.path, null, TrackMetadataUpdate(musicBrainz = MusicBrainzIds(releaseGroupId = group)))

            writer.write(file.path, null, TrackMetadataUpdate(musicBrainz = ids))

            val read = ExtendedTagKeys.read(requireNotNull(AudioTags.read(file))).musicBrainz
            assertEquals(ids.copy(releaseGroupId = group), read, extension)
        }
    }

    @Test
    fun `a field the editor did not touch is left alone`() = runTest {
        val file = fixture("flac")
        writer.write(file.path, null, TrackMetadataUpdate(title = "Nightcall", artist = "Kavinsky"))

        writer.write(file.path, null, TrackMetadataUpdate(title = "Nightcall 2"))

        val tag = AudioFileIO.read(file).tag
        assertEquals("Nightcall 2", tag.getFirst(FieldKey.TITLE))
        assertEquals("Kavinsky", tag.getFirst(FieldKey.ARTIST))
    }

    @Test
    fun `cover art is embedded in every container`() = runTest {
        listOf("mp3", "flac", "m4a", "ogg", "opus", "aac").forEach { extension ->
            val file = fixture(extension)

            writer.write(file.path, null, TrackMetadataUpdate(title = "Nightcall"), COVER)

            val artwork = AudioTags.read(file)?.firstArtwork
            assertTrue(artwork != null) { "$extension lost the cover" }
            assertArrayEquals(COVER, artwork?.binaryData, "$extension changed the cover bytes")
        }
    }

    @Test
    fun `a container with no tag writer is reported rather than failed`() = runTest {
        val wma = File.createTempFile("kitsu-fixture", ".wma").also { scratch += it }

        val result = writer.write(wma.path, null, TrackMetadataUpdate(title = "Nightcall"))

        assertInstanceOf(FileTagWriteResult.Unsupported::class.java, result)
    }

    @Test
    fun `a missing file fails instead of being reported as written`() = runTest {
        val result = writer.write("/nowhere/gone.mp3", null, TrackMetadataUpdate(title = "Nightcall"))

        assertInstanceOf(FileTagWriteResult.Failed::class.java, result)
    }

    @Test
    fun `a file that is not audio at all fails`() = runTest {
        val fake = File.createTempFile("kitsu-fixture", ".mp3").also { scratch += it }
        fake.writeText("this is not an mp3")

        val result = writer.write(fake.path, null, TrackMetadataUpdate(title = "Nightcall"))

        assertInstanceOf(FileTagWriteResult.Failed::class.java, result)
    }

    @Test
    fun `a cue sheet goes into a FLAC as its one CUESHEET comment, whatever case the old one had`() = runTest {
        val file = fixture("flac")
        AudioFileIO.read(file).also { audio ->
            (audio.tag as FlacTag).setField("cuesheet", "FILE \"old.wav\" WAVE")
            AudioFileIO.write(audio)
        }

        val result = writer.writeCueSheet(file.path, null, CUE_SHEET)

        assertInstanceOf(FileTagWriteResult.Written::class.java, result)
        assertEquals(CUE_SHEET, readEmbeddedCueSheetText(file))
        val tag = AudioFileIO.read(file).tag
        assertEquals(1, tag.fields.asSequence().count { it.id.equals("CUESHEET", ignoreCase = true) })
    }

    @Test
    fun `a cue sheet is not written into a file that is not FLAC`() = runTest {
        val file = fixture("mp3")

        val result = writer.writeCueSheet(file.path, null, CUE_SHEET)

        assertInstanceOf(FileTagWriteResult.Failed::class.java, result)
    }

    private suspend fun assertRoundTrips(extension: String) {
        val file = fixture(extension)

        val result = writer.write(file.path, null, FULL_UPDATE)

        assertInstanceOf(FileTagWriteResult.Written::class.java, result)
        val tag = requireNotNull(AudioTags.read(file))
        assertEquals("Nightcall", tag.getFirst(FieldKey.TITLE))
        assertEquals("Kavinsky", tag.getFirst(FieldKey.ARTIST))
        assertEquals("OutRun", tag.getFirst(FieldKey.ALBUM))
        assertEquals("Various Artists", tag.getFirst(FieldKey.ALBUM_ARTIST))
        assertEquals("Synthwave", tag.getFirst(FieldKey.GENRE))
        assertEquals("2013", tag.getFirst(FieldKey.YEAR))
        assertEquals("4", tag.getFirst(FieldKey.TRACK))
        assertEquals("1", tag.getFirst(FieldKey.DISC_NO))
    }

    /** A trim that remuxes or re-encodes writes a file without tags; they are carried over from the source. */
    @Test
    fun `tags and the cover travel into a file of another container`() = runTest {
        val source = fixture("mp3")
        writer.write(source.path, null, FULL_UPDATE.copy(musicBrainz = MUSIC_BRAINZ), COVER)
        val target = fixture("m4a")

        assertTrue(writer.copyTags(source, target))

        val tag = AudioFileIO.read(target).tag
        assertEquals("Nightcall", tag.getFirst(FieldKey.TITLE))
        assertEquals("Various Artists", tag.getFirst(FieldKey.ALBUM_ARTIST))
        assertArrayEquals(COVER, tag.firstArtwork.binaryData)
        assertEquals(EXTENDED, ExtendedTagKeys.read(tag).tags)
        assertEquals(MUSIC_BRAINZ, ExtendedTagKeys.read(tag).musicBrainz)
    }

    /** The data of every audio page, checksums verified, with the sequence numbers counted through. */
    private fun audioPagesOf(file: File): List<ByteArray> {
        val pages = DataInputStream(file.inputStream().buffered()).use { input ->
            generateSequence { OggPage.read(input) }.toList()
        }
        assertEquals(pages.indices.toList(), pages.map { it.sequence })
        return pages.dropWhile { it.granule <= 0 }.map { it.data }
    }

    private fun assertAudioPagesEqual(expected: List<ByteArray>, file: File) {
        val actual = audioPagesOf(file)
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (before, after) -> assertArrayEquals(before, after) }
    }

    /** A writable copy of the packaged fixture: the tests rewrite the file they are given. */
    private fun fixture(extension: String, resource: String = "silence", extensionOnDisk: String = extension): File {
        val source = requireNotNull(javaClass.getResourceAsStream("/tagfixtures/$resource.$extension")) {
            "missing fixture $resource.$extension"
        }
        val copy = File.createTempFile("kitsu-fixture", ".$extensionOnDisk").also { scratch += it }
        source.use { input -> copy.outputStream().use(input::copyTo) }
        return copy
    }

    private companion object {
        val FULL_UPDATE = TrackMetadataUpdate(
            title = "Nightcall",
            artist = "Kavinsky",
            album = "OutRun",
            albumArtist = "Various Artists",
            year = 2013,
            genre = "Synthwave",
            trackNumber = 4,
            discNumber = 1,
            extended = mapOf(
                ExtendedTag.COMPOSER to "Vincent Belorgey",
                ExtendedTag.LYRICIST to "Caroline Lovefoxxx",
                ExtendedTag.CONDUCTOR to "Nikolaus Harnoncourt",
                ExtendedTag.ORCHESTRA to "Concentus Musicus Wien",
                ExtendedTag.WORK to "Symphony No. 5",
                ExtendedTag.MOVEMENT to "Andante",
                ExtendedTag.MOVEMENT_NUMBER to "2",
                ExtendedTag.MOVEMENT_COUNT to "4",
                ExtendedTag.BPM to "92",
                ExtendedTag.TITLE_SORT to "Nightcall, The",
                ExtendedTag.ARTIST_SORT to "Belorgey, Vincent",
                ExtendedTag.ALBUM_SORT to "Outrun",
                ExtendedTag.ALBUM_ARTIST_SORT to "Artists, Various",
                ExtendedTag.COMPOSER_SORT to "Belorgey, Vincent",
            ),
        )

        val EXTENDED_UPDATE = FULL_UPDATE.extended

        val EXTENDED = ExtendedTags(
            composer = "Vincent Belorgey",
            lyricist = "Caroline Lovefoxxx",
            conductor = "Nikolaus Harnoncourt",
            orchestra = "Concentus Musicus Wien",
            work = "Symphony No. 5",
            movement = "Andante",
            movementNumber = 2,
            movementCount = 4,
            bpm = 92,
            titleSort = "Nightcall, The",
            artistSort = "Belorgey, Vincent",
            albumSort = "Outrun",
            albumArtistSort = "Artists, Various",
            composerSort = "Belorgey, Vincent",
        )

        val MUSIC_BRAINZ = MusicBrainzIds(
            recordingId = "b1c2f6d9-1f6d-4b6a-9b0c-6a1e8c1d4e7f",
            releaseTrackId = "2c4e6a8b-1d3f-4a5c-8b7d-9e0f1a2b3c4d",
            releaseId = "0f3c1a9e-5d2b-4c8a-8e7f-2b9d6c4a1e3b",
            releaseGroupId = "7d6c5b4a-3e2f-4a1b-9c8d-7e6f5a4b3c2d",
            artistIds = listOf("4e1a2b3c-6d7e-4f80-9a1b-2c3d4e5f6a7b", "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"),
            albumArtistIds = listOf("5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"),
            workIds = listOf("6a7b8c9d-0e1f-4a2b-9c3d-4e5f6a7b8c9d"),
        )

        const val CUE_SHEET = "FILE \"image.flac\" WAVE\r\n" +
            "  TRACK 01 AUDIO\r\n    TITLE \"Война\"\r\n    INDEX 01 00:00:00\r\n"

        /** The smallest thing every container accepts as a picture: the bytes go in and come back. */
        val COVER = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())

        /** Past what one Ogg page holds, once base64 has grown it by a third. */
        val LARGE_COVER = COVER + ByteArray(100_000) { it.toByte() }
    }
}
