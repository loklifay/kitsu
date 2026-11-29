package dev.loklifay.kitsu.domain.service.loudness

import dev.loklifay.kitsu.data.local.dao.LoudnessWriteTarget
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Which gains go into a file: the measurement, never over another tool's tags unless the measurement is trusted. */
class LoudnessTagsForTest {

    private val album = MeasuredLoudness(lufs = -21.0, peak = 0.95f)

    private fun target(trackGain: Float? = null, albumGain: Float? = null) = LoudnessWriteTarget(
        trackId = 1L,
        filePath = "/music/1.flac",
        dateModified = 1_000L,
        albumId = 7L,
        cueTrack = 0,
        cueSheet = null,
        fileSize = 1024L,
        integratedLufs = -20.0,
        peak = 0.5f,
        tagTrackGainDb = trackGain,
        tagAlbumGainDb = albumGain,
    )

    @Test
    fun `an untagged file gets its measurement and the album's`() {
        assertEquals(ReplayGainValues(2f, 0.5f, 3f, 0.95f), loudnessTagsFor(target(), album, LoudnessSource.TAGS))
    }

    @Test
    fun `without a whole album only the track's gain is written`() {
        assertEquals(ReplayGainValues(2f, 0.5f, null, null), loudnessTagsFor(target(), null, LoudnessSource.TAGS))
    }

    @Test
    fun `another tool's tags are kept while tags are trusted first`() {
        assertNull(loudnessTagsFor(target(trackGain = -7.5f), album, LoudnessSource.TAGS))
    }

    @Test
    fun `another tool's tags give way when the measurement is trusted first`() {
        val write = loudnessTagsFor(target(trackGain = -7.5f, albumGain = -6f), null, LoudnessSource.MEASUREMENT)

        assertEquals(ReplayGainValues(2f, 0.5f, null, null), write)
    }

    /** Kitsu wrote the track's gain before the album was whole; now the album's can follow. */
    @Test
    fun `the file's own measured gain takes the album's once there is one`() {
        assertEquals(
            ReplayGainValues(2f, 0.5f, 3f, 0.95f),
            loudnessTagsFor(target(trackGain = 2f), album, LoudnessSource.TAGS),
        )
    }

    @Test
    fun `a file that carries its measurement already is left alone`() {
        assertNull(loudnessTagsFor(target(trackGain = 2.004f, albumGain = 3f), album, LoudnessSource.MEASUREMENT))
    }
}
