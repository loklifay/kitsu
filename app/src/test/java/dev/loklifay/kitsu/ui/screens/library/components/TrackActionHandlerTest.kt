package dev.loklifay.kitsu.ui.screens.library.components

import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A cue track shares its file with the rest of the image, so nothing that rewrites, cuts or removes
 * the file is offered for it — but its tags live in its sheet, and the editor is.
 */
class TrackActionHandlerTest {

    private val handler = TrackActionHandler(supported = ALL_ACTIONS) { _, _ -> }

    @Test
    fun `a cue track offers the tag editor and none of the file actions`() {
        val offered = ALL_ACTIONS.filter { handler.offers(cueTrack, it) }.toSet()

        assertEquals(
            ALL_ACTIONS - setOf(TrackAction.Trim, TrackAction.Share, TrackAction.SetAsRingtone, TrackAction.Delete),
            offered,
        )
    }

    @Test
    fun `a cue track still leaves a playlist`() {
        assertEquals(true, handler.offers(cueTrack, TrackAction.Delete, removesEntry = true))
    }

    private val cueTrack = Track(
        id = 3,
        title = "Война",
        artist = "Кино",
        duration = 60_000L,
        filePath = "/music/image.flac",
        fileName = "image.flac",
        fileSize = 1L,
        cue = TrackCue(number = 3, startUs = 120_000_000L, endUs = null, sheetPath = "/music/image.cue"),
    )

    private companion object {
        val ALL_ACTIONS = setOf(
            TrackAction.PlayNow, TrackAction.AddToPlaylist, TrackAction.EditTags, TrackAction.Trim,
            TrackAction.Share, TrackAction.SetAsRingtone, TrackAction.FileInfo, TrackAction.Hide, TrackAction.Delete,
        )
    }
}
