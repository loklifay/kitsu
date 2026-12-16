package dev.loklifay.kitsu.ui.screens.settings.components

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The picker's visible tree is this flattening of cached listings: order, indent, and the hint under
 * a directory whose read has not come back.
 */
class FolderTreeTest {

    private val roots = listOf(entry("/storage/emulated/0", "Internal"))

    @Test
    fun `collapsed roots are the whole list`() {
        val rows = flattenFolderTree(roots, expanded = emptySet(), children = emptyMap())

        assertEquals(listOf("/storage/emulated/0"), rows.map { it.key })
        assertEquals(listOf(0), rows.map { it.depth })
    }

    @Test
    fun `expanding puts the children under their parent, one indent deeper`() {
        val rows = flattenFolderTree(
            roots = roots,
            expanded = setOf("/storage/emulated/0"),
            children = mapOf("/storage/emulated/0" to children("Music", "Podcasts")),
        )

        assertEquals(
            listOf("/storage/emulated/0", "/storage/emulated/0/Music", "/storage/emulated/0/Podcasts"),
            rows.map { it.key },
        )
        assertEquals(listOf(0, 1, 1), rows.map { it.depth })
    }

    @Test
    fun `a grandchild only appears once its own parent is expanded too`() {
        val expanded = setOf("/storage/emulated/0", "/storage/emulated/0/Music")
        val loaded = mapOf(
            "/storage/emulated/0" to children("Music"),
            "/storage/emulated/0/Music" to children("Music/Kavinsky"),
        )

        val collapsed = flattenFolderTree(roots, setOf("/storage/emulated/0"), loaded)
        val open = flattenFolderTree(roots, expanded, loaded)

        assertEquals(2, collapsed.size)
        assertEquals(listOf(0, 1, 2), open.map { it.depth })
    }

    @Test
    fun `a directory still being read shows nothing under it`() {
        val rows = flattenFolderTree(roots, setOf("/storage/emulated/0"), children = emptyMap())

        assertEquals(1, rows.size)
    }

    @Test
    fun `an empty directory says so, and an unreadable one says why`() {
        val empty = flattenFolderTree(
            roots,
            setOf("/storage/emulated/0"),
            mapOf("/storage/emulated/0" to FolderChildren(readable = true, entries = emptyList())),
        )
        val denied = flattenFolderTree(
            roots,
            setOf("/storage/emulated/0"),
            mapOf("/storage/emulated/0" to FolderChildren(readable = false, entries = emptyList())),
        )

        assertEquals(FolderRow.Hint("/storage/emulated/0", 1, readable = true), empty.last())
        assertEquals(FolderRow.Hint("/storage/emulated/0", 1, readable = false), denied.last())
    }

    @Test
    fun `a chevron stands for subfolders or for a listing that was refused`(@TempDir root: File) {
        File(root, "Music/Kavinsky").mkdirs()
        File(root, "Music/Kavinsky/song.mp3").writeText("")
        File(root, "Music/.thumbnails").mkdirs()

        assertEquals(listOf("Kavinsky"), readSubfolders(File(root, "Music").path).entries.map { it.name })
        assertTrue(readSubfolders(File(root, "Music").path).expandable)
        assertFalse(readSubfolders(File(root, "Music/Kavinsky").path).expandable)
        assertTrue(readSubfolders(File(root, "gone").path).expandable)
    }

    @Test
    fun `every row carries a key of its own`() {
        val rows = flattenFolderTree(
            roots = roots,
            expanded = setOf("/storage/emulated/0", "/storage/emulated/0/Music"),
            children = mapOf(
                "/storage/emulated/0" to children("Music", "Podcasts"),
                "/storage/emulated/0/Music" to FolderChildren(readable = true, entries = emptyList()),
            ),
        )

        val keys = rows.map { it.key }
        assertTrue(keys.size == keys.toSet().size, "duplicate keys in $keys")
    }

    private fun entry(path: String, name: String) = FolderEntry(path, name)

    private fun children(vararg names: String) = FolderChildren(
        readable = true,
        entries = names.map { entry("/storage/emulated/0/$it", it.substringAfterLast('/')) },
    )
}
