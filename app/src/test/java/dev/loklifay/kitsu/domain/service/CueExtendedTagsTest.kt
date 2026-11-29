package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.scanner.cue.CueTrackEdit
import dev.loklifay.kitsu.data.scanner.cue.parseCueSheet
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.service.tags.FileExtendedTags
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A cue track's extended tags: its composer is the sheet's SONGWRITER, and of the image's own tags it
 * keeps only those about the whole disc — a recording id or a tempo of the image is no track's.
 */
class CueExtendedTagsTest {

    private val sheet = requireNotNull(
        parseCueSheet(
            """
            SONGWRITER "Виктор Цой"
            FILE "album.flac" WAVE
              TRACK 01 AUDIO
                SONGWRITER "Юрий Каспарян"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                INDEX 01 03:00:00
            """.trimIndent(),
        ),
    )

    private val image = FileExtendedTags(
        tags = ExtendedTags(
            composer = "Various",
            composerSort = "Various",
            conductor = "Gergiev",
            work = "Whole disc",
            bpm = 120,
            albumSort = "Gruppa krovi",
        ),
        musicBrainz = MusicBrainzIds(recordingId = RECORDING, releaseId = RELEASE, artistIds = listOf(RECORDING)),
    )

    @Test
    fun `a track takes its own songwriter, else the sheet's, and only the disc-wide tags of the image`() {
        assertEquals(
            FileExtendedTags(
                tags = ExtendedTags(composer = "Юрий Каспарян", conductor = "Gergiev", albumSort = "Gruppa krovi"),
                musicBrainz = MusicBrainzIds(releaseId = RELEASE),
            ),
            image.forCueTrack(sheet, 1),
        )
        assertEquals("Виктор Цой", image.forCueTrack(sheet, 2).tags.composer)
    }

    @Test
    fun `without a songwriter in the sheet the image's composer stands, with its sort tag`() {
        val tags = image.forCueTrack(sheet = null, number = 1).tags

        assertEquals("Various", tags.composer)
        assertEquals("Various", tags.composerSort)
    }

    @Test
    fun `a composer edit becomes the edited tracks' SONGWRITER and nothing else of the extended tags`() {
        val updates = TrackMetadataUpdate(
            extended = mapOf(ExtendedTag.COMPOSER to "Георгий Гурьянов", ExtendedTag.BPM to "128"),
        )

        val edit = cueSheetEditOf(sheet, numbers = setOf(2), updates = updates, artists = emptyMap())

        assertEquals(mapOf(2 to CueTrackEdit(songwriter = "Георгий Гурьянов")), edit.tracks)
    }

    private companion object {
        const val RECORDING = "b1c2f6d9-1f6d-4b6a-9b0c-6a1e8c1d4e7f"
        const val RELEASE = "0f3c1a9e-5d2b-4c8a-8e7f-2b9d6c4a1e3b"
    }
}
