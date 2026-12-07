package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.TrackFileSource
import dev.loklifay.kitsu.data.scanner.cue.CueSheetIndex
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class WifiZipLayoutTest {

    @TempDir
    lateinit var folder: File

    @Test
    fun `two same-named images unpack each beside its own sheet`() {
        val first = album("one/Album", title = "Первый")
        val second = album("two/Album", title = "Второй")

        val entries = zipLayout(first.tracks(2) + second.tracks(2)) { File(it).isFile }
        val unpacked = unpack(entries)

        assertEquals(
            listOf("Album/CDImage.flac", "Album/CDImage.cue", "Album 2/CDImage.flac", "Album 2/CDImage.cue"),
            entries.map { it.entryName },
        )
        val index = CueSheetIndex()
        assertEquals("Первый", index.bindingFor(File(unpacked, "Album/CDImage.flac").path)?.sheet?.title)
        assertEquals("Второй", index.bindingFor(File(unpacked, "Album 2/CDImage.flac").path)?.sheet?.title)
    }

    @Test
    fun `plain files and an image with its sheet inside stay at the root, numbered apart`() {
        val firstSong = file("a/song.mp3")
        val secondSong = file("b/song.mp3")
        val embedded = file("c/Album.flac")
        val sheeted = album("d/Album", title = "Альбом")

        val entries = zipLayout(
            listOf(
                TrackFileSource(1L, firstSong.path, null),
                TrackFileSource(2L, embedded.path, embedded.path),
                TrackFileSource(3L, secondSong.path, null),
            ) + sheeted.tracks(1),
        ) { File(it).isFile }

        assertEquals(
            listOf("song.mp3", "Album.flac", "song 2.mp3", "Album/CDImage.flac", "Album/CDImage.cue"),
            entries.map { it.entryName },
        )
    }

    @Test
    fun `every image of a multi-file sheet shares its folder and the sheet goes in once`() {
        val dir = File(folder, "Live").also { it.mkdirs() }
        val sheet = File(dir, "Live.cue").also { it.writeText(sheetText("CD1.flac", title = "Live")) }
        val disc1 = File(dir, "CD1.flac").also { it.writeText("x") }
        val disc2 = File(dir, "CD2.flac").also { it.writeText("x") }

        val entries = zipLayout(
            listOf(
                TrackFileSource(1L, disc1.path, sheet.path),
                TrackFileSource(2L, disc2.path, sheet.path),
                TrackFileSource(3L, disc2.path, sheet.path),
            ),
        ) { File(it).isFile }

        assertEquals(listOf("Live/CD1.flac", "Live/Live.cue", "Live/CD2.flac"), entries.map { it.entryName })
    }

    private class Album(val image: File, val sheet: File) {
        fun tracks(count: Int) = List(count) { TrackFileSource(it.toLong(), image.path, sheet.path) }
    }

    private fun album(path: String, title: String): Album {
        val dir = File(folder, path).also { it.mkdirs() }
        val image = File(dir, "CDImage.flac").also { it.writeText(title) }
        val sheet = File(dir, "CDImage.cue").also { it.writeText(sheetText("CDImage.flac", title)) }
        return Album(image, sheet)
    }

    private fun file(path: String) = File(folder, path).also {
        it.parentFile?.mkdirs()
        it.writeText(path)
    }

    private fun unpack(entries: List<WifiZipEntry>): File {
        val root = File(folder, "unpacked")
        entries.forEach { entry ->
            File(entry.path).copyTo(File(root, entry.entryName))
        }
        return root
    }

    private fun sheetText(file: String, title: String) = """
        PERFORMER "Кино"
        TITLE "$title"
        FILE "$file" WAVE
          TRACK 01 AUDIO
            INDEX 01 00:00:00
          TRACK 02 AUDIO
            INDEX 01 04:46:00
    """.trimIndent()
}
