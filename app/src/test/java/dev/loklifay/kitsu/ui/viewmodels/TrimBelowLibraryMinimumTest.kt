package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.trim.TrimMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A trim result shorter than the scan's minimum leaves the library, so the editors count it before the save. */
class TrimBelowLibraryMinimumTest {

    private val whole = TrimEditorState(track = TRACK, durationMs = MINUTE, endMs = MINUTE)

    @Test
    fun `a replace cut below the minimum is counted, one just at it is not`() {
        assertEquals(1, whole.copy(endMs = 9_999).filesShorterThan(MINIMUM))
        assertEquals(0, whole.copy(endMs = 10_000).filesShorterThan(MINIMUM))
    }

    @Test
    fun `cut-out pieces count against the length a copy keeps`() {
        val edit = whole.copy(endMs = 19_000, cuts = listOf(5_000L..15_000L), mode = TrimMode.COPY)

        assertEquals(1, edit.filesShorterThan(MINIMUM))
    }

    @Test
    fun `a split counts each piece shorter than the minimum`() {
        val edit = whole.copy(cuts = listOf(5_000L..10_000L, 50_000L..55_000L), mode = TrimMode.SPLIT)

        assertEquals(2, edit.filesShorterThan(MINIMUM))
    }

    @Test
    fun `nothing is counted without a minimum or without an edit`() {
        assertEquals(0, whole.copy(endMs = 1_000).filesShorterThan(0))
        assertEquals(0, whole.copy(durationMs = 5_000, endMs = 5_000).filesShorterThan(MINIMUM))
    }

    @Test
    fun `a batch counts the tracks the cut brings below the minimum, not those it leaves alone`() {
        val tracks = listOf(TRACK.copy(duration = 15_000), TRACK.copy(duration = 25_000), TRACK.copy(duration = 4_000))

        assertEquals(1, tracksShorterThan(MINIMUM, tracks, headMs = 3_000, tailMs = 3_000))
        assertEquals(0, tracksShorterThan(0, tracks, headMs = 3_000, tailMs = 3_000))
    }

    private companion object {
        const val MINUTE = 60_000L
        const val MINIMUM = 10_000L
        val TRACK = Track(
            id = 1,
            title = "Track",
            artist = "Artist",
            duration = MINUTE,
            filePath = "/music/1.mp3",
            fileName = "1.mp3",
            fileSize = 1024,
        )
    }
}
