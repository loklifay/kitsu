package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.remote.api.MusicBrainzArtistCredit
import dev.loklifay.kitsu.data.remote.api.MusicBrainzEntityRef
import dev.loklifay.kitsu.data.remote.api.MusicBrainzMedium
import dev.loklifay.kitsu.data.remote.api.MusicBrainzMediumTrack
import dev.loklifay.kitsu.data.remote.api.MusicBrainzRecording
import dev.loklifay.kitsu.data.remote.api.MusicBrainzRecordingRelease
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Fields fill at once only on a title and artist match, release ids only for the typed album; else a list. */
class MusicBrainzLookupTest {

    private val cover =
        recording(COVER_ID, "Nightcall", "Some Tribute Band", ARTIST_B, release(OTHER_RELEASE, "Covers"))
    private val original = recording(
        RECORDING,
        "Nightcall",
        "Kavinsky",
        ARTIST_A,
        release(OTHER_RELEASE, "Nightcall EP"),
        release(RELEASE, "OutRun"),
    )

    @Test
    fun `the matching recording is chosen over a first answer by someone else, with its ids`() {
        val found = musicBrainzLookup(listOf(cover, original), "Nightcall", "Kavinsky", "OutRun")

        val metadata = (found as MusicBrainzLookup.Matched).metadata
        assertEquals("Kavinsky", metadata.artist)
        assertEquals("OutRun", metadata.album)
        assertEquals(
            MusicBrainzIds(
                recordingId = RECORDING,
                releaseTrackId = TRACK,
                releaseId = RELEASE,
                releaseGroupId = GROUP,
                artistIds = listOf(ARTIST_A),
            ),
            metadata.musicBrainz,
        )
    }

    @Test
    fun `without the album in the field the release ids stay out`() {
        val found = musicBrainzLookup(listOf(original), "Nightcall", "Kavinsky", album = "")

        val metadata = (found as MusicBrainzLookup.Matched).metadata
        assertEquals("Nightcall EP", metadata.album)
        assertEquals(MusicBrainzIds(recordingId = RECORDING, artistIds = listOf(ARTIST_A)), metadata.musicBrainz)
    }

    @Test
    fun `no match offers every recording on each of its releases, each with all its ids`() {
        val found = musicBrainzLookup(listOf(cover, original), "Nightcall", "Lovefoxxx", "OutRun")

        val options = (found as MusicBrainzLookup.Choices).options
        assertEquals(
            listOf("Covers", "Nightcall EP", "OutRun"),
            options.map { it.album },
        )
        assertEquals(RELEASE, options.last().musicBrainz?.releaseId)
        assertEquals(TRACK, options.last().musicBrainz?.releaseTrackId)
    }

    @Test
    fun `no answer at all is nothing found`() {
        assertNull(musicBrainzLookup(emptyList(), "Nightcall", "Kavinsky", "OutRun"))
    }

    private fun recording(
        id: String,
        title: String,
        artist: String,
        artistId: String,
        vararg releases: MusicBrainzRecordingRelease,
    ) = MusicBrainzRecording(
        id = id,
        title = title,
        artistCredit = listOf(MusicBrainzArtistCredit(artist, MusicBrainzEntityRef(artistId))),
        releases = releases.toList(),
    )

    private fun release(id: String, title: String) = MusicBrainzRecordingRelease(
        id = id,
        title = title,
        date = "2013-03-25",
        releaseGroup = MusicBrainzEntityRef(GROUP.takeIf { id == RELEASE }),
        media = listOf(MusicBrainzMedium(listOf(MusicBrainzMediumTrack(TRACK.takeIf { id == RELEASE }, "4")))),
    )

    private companion object {
        const val RECORDING = "b1c2f6d9-1f6d-4b6a-9b0c-6a1e8c1d4e7f"
        const val COVER_ID = "c1c2f6d9-1f6d-4b6a-9b0c-6a1e8c1d4e7f"
        const val RELEASE = "0f3c1a9e-5d2b-4c8a-8e7f-2b9d6c4a1e3b"
        const val OTHER_RELEASE = "1f3c1a9e-5d2b-4c8a-8e7f-2b9d6c4a1e3b"
        const val GROUP = "7d6c5b4a-3e2f-4a1b-9c8d-7e6f5a4b3c2d"
        const val TRACK = "8d6c5b4a-3e2f-4a1b-9c8d-7e6f5a4b3c2d"
        const val ARTIST_A = "4e1a2b3c-6d7e-4f80-9a1b-2c3d4e5f6a7b"
        const val ARTIST_B = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"
    }
}
