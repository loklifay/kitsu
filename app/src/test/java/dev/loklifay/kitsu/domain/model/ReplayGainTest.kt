package dev.loklifay.kitsu.domain.model

import dev.loklifay.kitsu.data.datastore.legacyReplayGainMode
import kotlin.math.log10
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReplayGainTest {

    private val tagged = ReplayGainValues(trackGainDb = -8f, trackPeak = 0.9f, albumGainDb = -6f, albumPeak = 0.95f)

    private fun ReplayGainSettings.db(tags: ReplayGainValues?, albumContext: Boolean = false): Float =
        (20 * log10(factorFor(tags, albumContext).toDouble())).toFloat()

    @Test
    fun `off leaves every track alone`() {
        assertEquals(1f, ReplayGainSettings(ReplayGainMode.OFF, preampDb = 6).factorFor(tagged, albumContext = true))
    }

    @Test
    fun `track mode takes the track gain plus the pre-amp`() {
        assertEquals(-5f, ReplayGainSettings(ReplayGainMode.TRACK, preampDb = 3).db(tagged), TOLERANCE)
    }

    @Test
    fun `album mode takes the album gain`() {
        assertEquals(-6f, ReplayGainSettings(ReplayGainMode.ALBUM).db(tagged), TOLERANCE)
    }

    @Test
    fun `auto takes the album gain only beside a track from the same album`() {
        val auto = ReplayGainSettings(ReplayGainMode.AUTO)

        assertEquals(-6f, auto.db(tagged, albumContext = true), TOLERANCE)
        assertEquals(-8f, auto.db(tagged, albumContext = false), TOLERANCE)
    }

    @Test
    fun `a missing gain of the chosen kind falls back to the other`() {
        val trackOnly = ReplayGainValues(trackGainDb = -8f, trackPeak = 0.9f)
        val albumOnly = ReplayGainValues(albumGainDb = -6f, albumPeak = 0.9f)

        assertEquals(-8f, ReplayGainSettings(ReplayGainMode.ALBUM).db(trackOnly), TOLERANCE)
        assertEquals(-6f, ReplayGainSettings(ReplayGainMode.TRACK).db(albumOnly), TOLERANCE)
    }

    @Test
    fun `a file without tags gets the untagged gain and no pre-amp`() {
        val settings = ReplayGainSettings(ReplayGainMode.TRACK, preampDb = 6, untaggedDb = -4)

        assertEquals(-4f, settings.db(ReplayGainValues.NONE), TOLERANCE)
        assertEquals(-4f, settings.db(null), TOLERANCE)
    }

    @Test
    fun `a boost stops where the peak reaches full scale`() {
        val quiet = ReplayGainValues(trackGainDb = 6f, trackPeak = 0.8f)

        assertEquals(1f / 0.8f, ReplayGainSettings(ReplayGainMode.TRACK).factorFor(quiet, false), 1e-4f)
    }

    /** Without a peak the clipping cannot be ruled out, so a positive gain is not applied. */
    @Test
    fun `a boost without a peak is not applied`() {
        val noPeak = ReplayGainValues(trackGainDb = 4f)

        assertEquals(1f, ReplayGainSettings(ReplayGainMode.TRACK).factorFor(noPeak, false))
        assertEquals(1f, ReplayGainSettings(ReplayGainMode.TRACK, untaggedDb = 3).factorFor(null, false))
    }

    @Test
    fun `an attenuation is applied whatever the peak`() {
        val loud = ReplayGainValues(trackGainDb = -9f, trackPeak = 1.2f)

        assertEquals(-9f, ReplayGainSettings(ReplayGainMode.TRACK).db(loud), TOLERANCE)
    }

    @Test
    fun `tag values are read with either decimal mark, a unicode minus and any unit`() {
        assertEquals(-6.5f, parseGainDb("-6.50 dB"))
        assertEquals(3.2f, parseGainDb("+3.2 dB"))
        assertEquals(-7.1f, parseGainDb("-7,1 dB"))
        assertEquals(-2f, parseGainDb("−2.00 dB"))
        assertEquals(0.987654f, parsePeak("0.987654"))
        assertNull(parseGainDb("loud"))
        assertNull(parsePeak("0"))
    }

    @Test
    fun `field names are matched regardless of case`() {
        val tags = parseReplayGainTags(
            mapOf(
                "REPLAYGAIN_TRACK_GAIN" to "-8.00 dB",
                "replaygain_track_peak" to "0.9",
                "Replaygain_Album_Gain" to "-6.00 dB",
                "REPLAYGAIN_ALBUM_PEAK" to "0.95",
            ),
        )

        assertEquals(tagged, tags)
    }

    /** R128 is Q7.8 against −23 LUFS; ReplayGain's reference is 5 dB louder. */
    @Test
    fun `opus R128 gains are converted to the ReplayGain reference`() {
        val tags = parseReplayGainTags(mapOf("R128_TRACK_GAIN" to "-768", "R128_ALBUM_GAIN" to "0"))

        assertEquals(2f, tags.trackGainDb)
        assertEquals(5f, tags.albumGainDb)
    }

    @Test
    fun `either strength of the old boost becomes track gain`() {
        assertEquals("track", legacyReplayGainMode("track"))
        assertEquals("track", legacyReplayGainMode("album"))
        assertNull(legacyReplayGainMode("off"))
        assertNull(legacyReplayGainMode(null))
    }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
