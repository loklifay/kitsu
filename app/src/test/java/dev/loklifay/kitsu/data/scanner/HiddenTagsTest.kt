package dev.loklifay.kitsu.data.scanner

import java.io.File
import java.nio.file.Files
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** Android's AAC extractor skips the ID3 tag of a raw `.aac`, so the scan reads it itself; the fixture has no album. */
class HiddenTagsTest {

    private val folder = Files.createTempDirectory("kitsu-hidden-tags").toFile()

    @AfterEach
    fun tearDown() {
        folder.deleteRecursively()
    }

    @Test
    fun `raw aac takes its own tag over what the platform made of the file`() {
        val file = fixture("silence-id3.aac")

        val scanned = platformRead(file).withHiddenTags()

        assertEquals("Тишина", scanned.title)
        assertEquals("ffmpeg", scanned.artist)
        assertEquals(7, scanned.trackNumber)
        assertEquals(folder.name, scanned.album)
        assertEquals(true, scanned.albumMayBeFolderName)
    }

    @Test
    fun `raw aac without a tag stays as the platform read it`() {
        val scanned = platformRead(fixture("silence.aac"))

        assertSame(scanned, scanned.withHiddenTags())
    }

    @Test
    fun `a file the platform reads itself is not opened again`() {
        val scanned = platformRead(fixture("silence.mp3"))

        assertSame(scanned, scanned.withHiddenTags())
    }

    /** What MediaStore reports for an untagged file: its name as the title and its folder as the album. */
    private fun platformRead(file: File) = ScannedTrackData(
        title = file.nameWithoutExtension,
        artist = "",
        album = folder.name,
        duration = 200,
        filePath = file.path,
        fileName = file.name,
        fileSize = file.length(),
        folderPath = folder.path,
        dateModified = file.lastModified(),
        albumMayBeFolderName = true,
    )

    private fun fixture(name: String): File {
        val source = requireNotNull(javaClass.getResourceAsStream("/tagfixtures/$name")) { "missing fixture $name" }
        val copy = File(folder, name)
        source.use { input -> copy.outputStream().use(input::copyTo) }
        return copy
    }
}
