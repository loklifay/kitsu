package dev.loklifay.kitsu.util

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The scanned and excluded folders follow a folder renamed from the browser, or the next scan prunes it.
 * Paths use the platform separator, which the code compares on.
 */
class MovedUnderTest {

    private fun path(vararg parts: String) = parts.joinToString(File.separator, prefix = File.separator)

    @Test
    fun `the renamed folder and what lies under it move, a sibling sharing its prefix does not`() {
        val moved = movedUnder(
            listOf(music("A"), music("A", "Live"), music("AB")),
            from = music("A"),
            to = music("B"),
        )

        assertEquals(listOf(music("B"), music("B", "Live"), music("AB")), moved)
    }

    private fun music(vararg parts: String) = path("storage", "emulated", "0", "Music", *parts)
}
