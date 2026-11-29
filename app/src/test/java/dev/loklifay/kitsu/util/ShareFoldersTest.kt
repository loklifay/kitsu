package dev.loklifay.kitsu.util

import java.io.File
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** A second share must not take away the file the first receiver has not opened yet. */
class ShareFoldersTest {

    @Test
    fun `a second share leaves the first one's file where it was`(@TempDir root: File) {
        val first = File(newShareFolder(root, KEEP_MS, NOW), "cover.jpg").apply { writeText("first") }

        val second = newShareFolder(root, KEEP_MS, NOW + 1)

        assertTrue(first.exists())
        assertNotEquals(first.parentFile, second)
    }

    @Test
    fun `a share older than the keep time is swept by the next one`(@TempDir root: File) {
        val old = newShareFolder(root, KEEP_MS, NOW).apply { setLastModified(NOW - KEEP_MS - 1) }

        newShareFolder(root, KEEP_MS, NOW)

        assertFalse(old.exists())
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
        const val KEEP_MS = 60 * 60 * 1000L
    }
}
