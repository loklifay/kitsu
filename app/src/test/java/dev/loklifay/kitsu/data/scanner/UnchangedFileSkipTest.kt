package dev.loklifay.kitsu.data.scanner

import android.media.MediaMetadataRetriever
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowMediaMetadataRetriever

/**
 * A full scan leaves a file unopened when it has not been modified since the library read it.
 */
@RunWith(RobolectricTestRunner::class)
class UnchangedFileSkipTest {

    private lateinit var musicDir: File

    @Before
    fun setUp() {
        musicDir = File.createTempFile("kitsu-walk", "").also {
            it.delete()
            it.mkdirs()
        }
    }

    @After
    fun tearDown() {
        musicDir.deleteRecursively()
    }

    @Test
    fun `a file not modified since the library read it is not opened`() {
        val unchanged = audioFile("unchanged.mp3")
        val changed = audioFile("changed.mp3")
        val added = audioFile("added.mp3")

        val scan = FileSystemScanner().scan(
            folderPaths = listOf(musicDir.absolutePath),
            storedModifiedAt = mapOf(
                unchanged.absolutePath to unchanged.lastModified(),
                changed.absolutePath to changed.lastModified() - 60_000L,
            ),
        )

        assertEquals(listOf(unchanged.absolutePath), scan.unchangedPaths)
        assertEquals(setOf(changed.absolutePath, added.absolutePath), scan.tracks.map { it.filePath }.toSet())
    }

    @Test
    fun `an unchanged file beside a cue sheet is opened, since the sheet may cut it now`() {
        val image = audioFile("image.flac")
        File(musicDir, "image.cue").writeText("FILE \"image.flac\" WAVE\n")

        val scan = FileSystemScanner().scan(
            folderPaths = listOf(musicDir.absolutePath),
            storedModifiedAt = mapOf(image.absolutePath to image.lastModified()),
        )

        assertEquals(emptyList<String>(), scan.unchangedPaths)
        assertEquals(listOf(image.absolutePath), scan.tracks.map { it.filePath })
    }

    /** Every file carries readable tags, so one that was opened would show up among the tracks. */
    private fun audioFile(name: String): File = File(musicDir, name).also { file ->
        file.writeText("x")
        ShadowMediaMetadataRetriever.addMetadata(
            file.absolutePath,
            MediaMetadataRetriever.METADATA_KEY_DURATION,
            "200000",
        )
    }
}
