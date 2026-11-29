package dev.loklifay.kitsu.data.scanner

import java.io.File
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Exclusion is not a string prefix: `/…/Music` must not take `/…/MusicVideos`; the prune asks the same question.
 * Paths use the platform separator, which the code compares on.
 */
class ExcludedFolderMatchTest {

    private fun path(vararg parts: String) = parts.joinToString(File.separator, prefix = File.separator)

    private val music = path("storage", "emulated", "0", "Music")
    private val excluded = setOf(music)

    @Test
    fun `a sibling folder whose name merely starts the same is not excluded`() {
        assertFalse(isInsideExcluded(music + "Videos", excluded))
        assertFalse(isInsideExcluded(music + "_old", excluded))
    }

    @Test
    fun `the excluded folder itself and everything under it are excluded`() {
        assertTrue(isInsideExcluded(music, excluded))
        assertTrue(isInsideExcluded(music + File.separator + "Kavinsky", excluded))
    }

    @Test
    fun `a trailing separator on the excluded path changes nothing`() {
        val withSeparator = setOf(music + File.separator)

        assertTrue(isInsideExcluded(music, withSeparator))
        assertTrue(isInsideExcluded(music + File.separator + "Kavinsky", withSeparator))
        assertFalse(isInsideExcluded(music + "Videos", withSeparator))
    }

    @Test
    fun `nothing is excluded when no folder is`() {
        assertFalse(isInsideExcluded(music, emptySet()))
    }
}
