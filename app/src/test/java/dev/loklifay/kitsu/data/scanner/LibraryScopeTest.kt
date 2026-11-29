package dev.loklifay.kitsu.data.scanner

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The one answer the scanners, the prune and a Wi-Fi upload share about which files the library
 * holds. Paths use the platform separator, which is what the scope splits on.
 */
class LibraryScopeTest {

    private fun path(vararg parts: String) = parts.joinToString(File.separator, prefix = File.separator)

    private val music = path("storage", "emulated", "0", "Music")

    @Test
    fun `a dot folder anywhere below the volume hides what it holds, a dot folder name does not leak to siblings`() {
        val scope = LibraryScope()

        assertFalse(scope.admitsFile(path("storage", "emulated", "0", "Music", ".stash", "Album", "a.mp3")))
        assertTrue(scope.admitsFile(path("storage", "emulated", "0", "Music", "stash.old", "a.mp3")))
    }

    @Test
    fun `a dot file is hidden like a dot folder`() {
        assertFalse(LibraryScope().admitsFile(music + File.separator + ".intro.mp3"))
        assertTrue(LibraryScope(hideDotFolders = false).admitsFile(music + File.separator + ".intro.mp3"))
    }

    @Test
    fun `a rule matches a whole folder name and ignores case`() {
        val scope = LibraryScope(hiddenFolderPatterns = LibraryScope.compilePatterns(listOf("podcasts?")))

        assertFalse(scope.admitsFile(path("storage", "emulated", "0", "Music", "Podcasts", "a.mp3")))
        assertTrue(scope.admitsFile(path("storage", "emulated", "0", "Music", "My Podcasts", "a.mp3")))
    }

    @Test
    fun `a rule cannot hide the storage volume itself`() {
        val scope = LibraryScope(hiddenFolderPatterns = LibraryScope.compilePatterns(listOf("\\d+", "emulated")))

        assertTrue(scope.admitsFile(music + File.separator + "a.mp3"))
        assertTrue(scope.admitsFile(path("storage", "1A2B-3C4D", "Music", "a.mp3")))
    }

    @Test
    fun `with roots, only what lies under one of them belongs`() {
        val kitsu = music + File.separator + "Kitsu"
        val scope = LibraryScope(roots = listOf(kitsu))

        assertTrue(scope.admitsFile(kitsu + File.separator + "Album" + File.separator + "a.mp3"))
        assertFalse(scope.admitsFile(music + File.separator + "a.mp3"))
        assertFalse(scope.admitsFile(music + File.separator + "KitsuOld" + File.separator + "a.mp3"))
    }

    @Test
    fun `an exclusion inside a root still applies`() {
        val scope = LibraryScope(roots = listOf(music), excludedPaths = setOf(music + File.separator + "Voice"))

        assertFalse(scope.admitsFile(music + File.separator + "Voice" + File.separator + "a.mp3"))
        assertTrue(scope.admitsFile(music + File.separator + "Songs" + File.separator + "a.mp3"))
    }

    @Test
    fun `a malformed rule is left out rather than failing the scan`() {
        assertEquals(1, LibraryScope.compilePatterns(listOf("(unclosed", "ok", " ")).size)
    }

    @Test
    fun `a nomedia file hides its folder and everything under it, unless hidden folders are scanned`(
        @TempDir root: File,
    ) {
        val album = File(root, "Voice").also {
            it.mkdirs()
            File(it, ".nomedia").createNewFile()
        }
        val nested = File(album, "2024").also { it.mkdirs() }
        val sibling = File(root, "Songs").also { it.mkdirs() }

        val scope = LibraryScope()
        assertFalse(scope.admitsFile(File(nested, "a.mp3").path))
        assertTrue(scope.admitsFile(File(sibling, "a.mp3").path))
        assertTrue(LibraryScope(hideDotFolders = false).admitsFile(File(nested, "a.mp3").path))
    }
}
