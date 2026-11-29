package dev.loklifay.kitsu.data.scanner

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** A cancelled scan of a large card has to leave the walk at once, not after visiting every folder. */
class FolderWalkStopTest {

    private val scanner = FileSystemScanner()

    @Test
    fun `the walk stops as soon as it is told to`(@TempDir root: File) {
        repeat(FOLDERS) { folder ->
            File(root, "album $folder").apply { mkdirs() }.let { dir ->
                repeat(FILES_PER_FOLDER) { File(dir, "track $it.mp3").writeText("x") }
            }
        }
        var asked = 0

        val counted = scanner.estimateFileCount(listOf(root.absolutePath), stop = { ++asked > STOP_AFTER })

        assertEquals(FOLDERS * FILES_PER_FOLDER, scanner.estimateFileCount(listOf(root.absolutePath)))
        assert(counted < FOLDERS * FILES_PER_FOLDER) { "walked $counted files after being stopped" }
    }

    private companion object {
        const val FOLDERS = 5
        const val FILES_PER_FOLDER = 4
        const val STOP_AFTER = 3
    }
}
