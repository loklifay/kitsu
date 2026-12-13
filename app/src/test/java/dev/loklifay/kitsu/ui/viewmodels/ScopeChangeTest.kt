package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.local.dao.TrackPath
import dev.loklifay.kitsu.domain.service.tracksLeaving
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A change to the library's scope is counted before it is applied, and that count is what the
 * confirmation shows, so the count and the edit have to agree with what the next scan prunes.
 */
class ScopeChangeTest {

    private fun path(vararg parts: String) = parts.joinToString(File.separator, prefix = File.separator)

    private val music = path("storage", "emulated", "0", "Music")
    private val podcasts = music + File.separator + "Podcasts"

    @Test
    fun `excluding from the folder list adds to the stored exclusions once`() {
        val old = music + File.separator + "Old"
        val before = ScannerPreferences(excludedFolders = listOf(old))

        val once = ScopeChange.ExcludeFolder(podcasts).applyTo(before)
        val twice = ScopeChange.ExcludeFolder(podcasts).applyTo(once)

        assertEquals(listOf(old, podcasts), twice.excludedFolders)
    }

    @Test
    fun `editing only the exclusions keeps the chosen folders`() {
        val before = ScannerPreferences(scanFolders = listOf("a"))

        val after = ScopeChange.Excluded(listOf("b")).applyTo(before)

        assertEquals(listOf("a"), after.scanFolders)
        assertEquals(listOf("b"), after.excludedFolders)
    }

    @Test
    fun `the tracks counted as leaving are exactly those the new scope refuses`() {
        val library = rows(
            music + File.separator + "a.mp3",
            podcasts + File.separator + "b.mp3",
            podcasts + File.separator + "c.mp3",
        )

        val next = ScopeChange.HiddenPatterns(listOf("podcasts")).applyTo(ScannerPreferences())

        assertEquals(2, tracksLeaving(library, next).size)
        assertEquals(0, tracksLeaving(library, ScannerPreferences()).size)
    }

    @Test
    fun `a duration change counts the tracks the next scan's filter drops, once each`() {
        val short = music + File.separator + "intro.mp3"
        val podcast = podcasts + File.separator + "episode.mp3"
        val library = rows(music + File.separator + "a.mp3", short, podcast)

        val next = ScopeChange.HiddenPatterns(listOf("podcasts"))
            .applyTo(ScopeChange.Duration(minSeconds = 30, maxMinutes = 0).applyTo(ScannerPreferences()))

        assertEquals(30, next.minTrackDuration)
        assertEquals(2, tracksLeaving(library, next, outsideDuration = setOf(2L, 3L)).size)
    }

    @Test
    fun `a short track of a cue image leaves alone, not with the image's other tracks`() {
        val image = music + File.separator + "album.flac"
        val library = listOf(TrackPath(1, image), TrackPath(2, image), TrackPath(3, image))

        val next = ScopeChange.Duration(minSeconds = 30, maxMinutes = 0).applyTo(ScannerPreferences())

        assertEquals(1, tracksLeaving(library, next, outsideDuration = setOf(2L)).size)
    }

    private fun rows(vararg paths: String) = paths.mapIndexed { index, path -> TrackPath(index + 1L, path) }
}
