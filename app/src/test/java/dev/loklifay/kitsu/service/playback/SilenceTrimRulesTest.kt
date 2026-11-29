package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.data.local.entity.TrackSilenceEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A cached boundary is trusted only while it implies a small trim: a large one means a silence
 * duration was stored where a position belongs, which would end the track at about five seconds.
 */
class SilenceTrimRulesTest {

    private val trackDuration = 240_000L
    private val threshold = -50

    @Test
    fun `a track that was never analysed is analysed`() {
        assertTrue(SilenceTrim.needsAnalysis(null, trackDuration, threshold))
    }

    @Test
    fun `a plausible cached boundary is trusted`() {
        val silence = TrackSilenceEntity(1, 1_500L, trackDuration - 2_000L, threshold)
        assertFalse(SilenceTrim.needsAnalysis(silence, trackDuration, threshold))
    }

    @Test
    fun `a boundary implying a huge trim is re-analysed`() {
        assertTrue(SilenceTrim.needsAnalysis(TrackSilenceEntity(1, 0L, 4_000L, threshold), trackDuration, threshold))
    }

    /** What counts as silence moved, so where it ends has to be found again. */
    @Test
    fun `a boundary found at another threshold is re-analysed`() {
        val silence = TrackSilenceEntity(1, 1_500L, trackDuration - 2_000L, thresholdDb = -60)
        assertTrue(SilenceTrim.needsAnalysis(silence, trackDuration, threshold))
    }

    /** Rows analysed before v25 carry no threshold, and nothing says which one they were found at. */
    @Test
    fun `a boundary whose threshold was never recorded is re-analysed`() {
        val silence = TrackSilenceEntity(1, 1_500L, trackDuration - 2_000L, thresholdDb = null)
        assertTrue(SilenceTrim.needsAnalysis(silence, trackDuration, threshold))
    }

    @Test
    fun `both edges of a plausibly trimmed track are kept`() {
        val trim = SilenceTrim.of(TrackSilenceEntity(1, 1_500L, trackDuration - 3_000L, threshold), trackDuration)

        assertEquals(1_500L, trim.contentStartMs)
        assertEquals(trackDuration - 3_000L, trim.contentEndMs)
    }

    @Test
    fun `a leading silence longer than the cap is a mis-detection`() {
        val silence = TrackSilenceEntity(1, 45_000L, trackDuration, threshold)

        assertNull(SilenceTrim.contentStartOf(45_000L))
        assertNull(SilenceTrim.of(silence, trackDuration).contentStartMs)
    }

    @Test
    fun `a track with no silence at either edge is trimmed nowhere`() {
        val trim = SilenceTrim.of(TrackSilenceEntity(1, 0L, trackDuration, threshold), trackDuration)

        assertNull(trim.contentStartMs)
        assertNull(trim.contentEndMs)
    }

    /** Too short to trim is still measured: whether two tracks join without a pause depends on it. */
    @Test
    fun `the silence at both edges is measured even where nothing is trimmed`() {
        val trim = SilenceTrim.of(TrackSilenceEntity(1, 0L, trackDuration - 60_000L, threshold), trackDuration)

        assertNull(trim.contentEndMs)
        assertEquals(SilenceTrim.EdgeSilence(leadingMs = 0L, trailingMs = 60_000L), trim.edgeSilence)
        assertNull(SilenceTrim.NONE.edgeSilence)
    }

    @Test
    fun `an end past the length of the track leaves it alone`() {
        val trim = SilenceTrim.of(TrackSilenceEntity(1, 0L, trackDuration + 500L, threshold), trackDuration)

        assertNull(trim.contentEndMs)
    }

    @Test
    fun `an item ends where the trim says`() {
        val item = MediaItem.Builder().setMediaId("1").build()

        assertEquals(200_000L, item.endingAt(200_000L).clippingConfiguration.endPositionMs)
        assertEquals(C.TIME_END_OF_SOURCE, item.endingAt(200_000L).endingAt(null).clippingConfiguration.endPositionMs)
    }

    /** Replacing an item that already ends there would be a timeline change for nothing. */
    @Test
    fun `an item already ending there is handed back untouched`() {
        val unclipped = MediaItem.Builder().setMediaId("1").build()
        val clipped = unclipped.endingAt(200_000L)

        assertSame(clipped, clipped.endingAt(200_000L))
        assertSame(unclipped, unclipped.endingAt(null))
    }

    @Test
    fun `everything that changed is replaced in one range`() {
        assertEquals(listOf(2..5), SilenceTrimmer.rangesAround(setOf(2, 4, 5), skippedIndex = 9))
        assertEquals(listOf(2..5), SilenceTrimmer.rangesAround(setOf(2, 4, 5), skippedIndex = 4))
    }

    /** The playing track is left out of the range when its own end must stay where it is. */
    @Test
    fun `a range splits around the item that stays as it is`() {
        assertEquals(listOf(2..3, 5..7), SilenceTrimmer.rangesAround(setOf(2, 3, 7), skippedIndex = 4))
        assertEquals(listOf(3..7), SilenceTrimmer.rangesAround(setOf(3, 7), skippedIndex = 2))
    }

    @Test
    fun `a mode is read off the stored preference value`() {
        assertEquals(SilenceSkipMode.BOTH, SilenceSkipMode.fromKey("both"))
        assertEquals(SilenceSkipMode.OFF, SilenceSkipMode.fromKey("nonsense"))
        assertTrue(SilenceSkipMode.START.trimsStart)
        assertFalse(SilenceSkipMode.START.trimsEnd)
    }
}
