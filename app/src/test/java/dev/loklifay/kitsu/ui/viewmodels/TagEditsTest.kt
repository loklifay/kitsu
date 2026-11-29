package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.domain.service.TrackMetadataUpdate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A save writes only what the user changed, and "Save (N)" counts exactly that; a batch leaves a
 * field alone unless it was set or cleared.
 */
class TagEditsTest {

    private val initial = TagValues(
        title = "Song",
        artist = "Band",
        album = "Record",
        albumArtist = "Band",
        year = "1999",
        genre = "Rock",
        trackNumber = "3",
        discNumber = "1",
    )

    @Test
    fun `nothing changed writes nothing`() {
        val update = initial.updateFrom(initial)

        assertEquals(TrackMetadataUpdate(), update)
        assertEquals(0, update.fieldCount)
    }

    @Test
    fun `only the changed fields are written`() {
        val update = initial.copy(artist = "Other", year = "2001").updateFrom(initial)

        assertEquals(TrackMetadataUpdate(artist = "Other", year = 2001), update)
        assertEquals(2, update.fieldCount)
    }

    @Test
    fun `an emptied optional tag is cleared but an emptied title is not`() {
        val update = initial.copy(title = "", album = " ", genre = "").updateFrom(initial)

        assertEquals(TrackMetadataUpdate(album = "", genre = ""), update)
    }

    @Test
    fun `an emptied year is cleared, a year never set is not`() {
        val update = initial.copy(year = " ").updateFrom(initial)

        assertEquals(TrackMetadataUpdate(clearYear = true), update)
        assertEquals(1, update.fieldCount)
        assertEquals(TrackMetadataUpdate(), initial.copy(year = "").updateFrom(initial.copy(year = "")))
    }

    @Test
    fun `a number that does not parse is not a change`() {
        assertEquals(0, initial.copy(trackNumber = "x").updateFrom(initial).fieldCount)
        assertEquals(0, initial.copy(year = " 1999 ").updateFrom(initial).fieldCount)
    }

    @Test
    fun `an extended tag is written when it changes and cleared when emptied`() {
        val withTags = initial.copy(
            extended = mapOf(ExtendedTag.COMPOSER to "Bach", ExtendedTag.WORK to "Mass in B minor"),
        )

        val update = withTags.copy(
            extended = mapOf(ExtendedTag.COMPOSER to " J. S. Bach ", ExtendedTag.CONDUCTOR to "Gardiner"),
        ).updateFrom(withTags)

        assertEquals(
            mapOf(ExtendedTag.COMPOSER to "J. S. Bach", ExtendedTag.WORK to "", ExtendedTag.CONDUCTOR to "Gardiner"),
            update.extended,
        )
        assertEquals(3, update.fieldCount)
    }

    @Test
    fun `an extended number is written as the number it reads as, and a non-number is not a change`() {
        val withBpm = initial.copy(extended = mapOf(ExtendedTag.BPM to "120"))

        assertEquals(0, withBpm.copy(extended = mapOf(ExtendedTag.BPM to "120.0")).updateFrom(withBpm).fieldCount)
        assertEquals(0, withBpm.copy(extended = mapOf(ExtendedTag.BPM to "fast")).updateFrom(withBpm).fieldCount)
        assertEquals(
            mapOf(ExtendedTag.MOVEMENT_NUMBER to "4"),
            initial.copy(extended = mapOf(ExtendedTag.MOVEMENT_NUMBER to "IV")).updateFrom(initial).extended,
        )
    }

    @Test
    fun `a batch writes the album-wide extended tags it was given`() {
        val update = batchUpdateOf(
            mapOf(
                BatchTagField.COMPOSER to BatchFieldEdit.Set("Bach"),
                BatchTagField.ALBUM_SORT to BatchFieldEdit.Clear,
            ),
        )

        assertEquals(mapOf(ExtendedTag.COMPOSER to "Bach", ExtendedTag.ALBUM_SORT to ""), update.extended)
    }

    @Test
    fun `a batch keeps every field it was not told about`() {
        val update = batchUpdateOf(mapOf(BatchTagField.GENRE to BatchFieldEdit.Set(" Jazz ")))

        assertEquals(TrackMetadataUpdate(genre = "Jazz"), update)
    }

    @Test
    fun `a batch clears only the tags that may be empty`() {
        val update = batchUpdateOf(
            mapOf(
                BatchTagField.ALBUM to BatchFieldEdit.Clear,
                BatchTagField.ARTIST to BatchFieldEdit.Clear,
                BatchTagField.YEAR to BatchFieldEdit.Clear,
            ),
        )

        assertEquals(TrackMetadataUpdate(album = "", clearYear = true), update)
        assertEquals(2, update.fieldCount)
    }

    @Test
    fun `a blank set in a batch is a keep`() {
        assertEquals(0, batchUpdateOf(mapOf(BatchTagField.ARTIST to BatchFieldEdit.Set("  "))).fieldCount)
    }

    @Test
    fun `a batch year must be a year`() {
        assertTrue(batchYearValid(BatchFieldEdit.Set("1987")))
        assertTrue(batchYearValid(BatchFieldEdit.Keep))
        assertFalse(batchYearValid(BatchFieldEdit.Set("87s")))
        assertFalse(batchYearValid(BatchFieldEdit.Set("0")))
    }

    @Test
    fun `batch edits survive being saved as strings`() {
        val edits = mapOf(
            BatchTagField.ALBUM to BatchFieldEdit.Clear,
            BatchTagField.ARTIST to BatchFieldEdit.Set("A|B"),
            BatchTagField.GENRE to BatchFieldEdit.Keep,
        )

        assertEquals(edits - BatchTagField.GENRE, decodeBatchEdits(encodeBatchEdits(edits)))
    }

    @Test
    fun `a batch of small files is not worth a warning`() {
        val tracks = List(10) { file("/m/$it.mp3", size = 10L * MIB) }

        assertNull(batchRewriteWorthWarning(tracks))
    }

    @Test
    fun `a batch that rewrites hundreds of megabytes says how much`() {
        val tracks = List(20) { file("/m/$it.flac", size = 30L * MIB) }

        assertEquals(600L * MIB, batchRewriteWorthWarning(tracks))
    }

    /** A cue track's edit goes into its sheet, so the image it is cut from is never rewritten for it. */
    @Test
    fun `cue tracks do not count their image`() {
        val image = "/m/disc.flac"
        val tracks = List(12) { file(image, size = 450L * MIB, cue = TrackCue(it + 1, 0, null, "/m/disc.cue")) } +
            file("/m/single.flac", size = 60L * MIB)

        assertNull(batchRewriteWorthWarning(tracks))
    }

    private fun file(path: String, size: Long, cue: TrackCue? = null) = Track(
        id = path.hashCode().toLong(),
        title = "Song",
        artist = "Band",
        duration = 200_000,
        filePath = path,
        fileName = path.substringAfterLast('/'),
        fileSize = size,
        cue = cue,
    )

    private companion object {
        const val MIB = 1024L * 1024
    }
}
