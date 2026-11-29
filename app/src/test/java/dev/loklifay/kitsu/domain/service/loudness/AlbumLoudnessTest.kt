package dev.loklifay.kitsu.domain.service.loudness

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** An album gain is offered only once the whole album can speak for it. */
class AlbumLoudnessTest {

    private fun measured(dbfs: Double, peak: Float): AlbumTrackLoudness {
        val meter = LoudnessMeter(RATE, channels = 2).apply { tone(dbfs, seconds = 5) }
        return AlbumTrackLoudness(tagged = false, measured = true, histogram = meter.histogram, peak = peak)
    }

    @Test
    fun `an album with a track still to measure has no album gain yet`() {
        val waiting = AlbumTrackLoudness(tagged = false, measured = false, histogram = null, peak = null)

        assertNull(albumLoudness(listOf(measured(-20.0, 0.5f), waiting)))
    }

    @Test
    fun `tagged tracks keep their tags and stay out of the measurement`() {
        val tagged = AlbumTrackLoudness(tagged = true, measured = false, histogram = null, peak = null)

        val album = albumLoudness(listOf(measured(-20.0, 0.5f), tagged))

        assertEquals(-20.0, album?.lufs ?: 0.0, TOLERANCE)
    }

    /** Its tags may be Kitsu's own, written from that very measurement; the album is whole with it. */
    @Test
    fun `a tagged track that was measured counts toward the album`() {
        val meter = LoudnessMeter(RATE, channels = 2).apply { tone(-24.0, seconds = 5) }
        val tagged = AlbumTrackLoudness(tagged = true, measured = true, histogram = meter.histogram, peak = 0.8f)

        val album = albumLoudness(listOf(measured(-24.0, 0.5f), tagged))

        assertEquals(-24.0, album?.lufs ?: 0.0, TOLERANCE)
        assertEquals(0.8f, album?.peak)
    }

    @Test
    fun `the album peak is its loudest track's`() {
        val album = albumLoudness(listOf(measured(-20.0, 0.5f), measured(-24.0, 0.8f)))

        assertEquals(0.8f, album?.peak)
    }

    @Test
    fun `a track that could not be measured does not hold the album back`() {
        val unmeasurable = AlbumTrackLoudness(tagged = false, measured = true, histogram = null, peak = null)

        val album = albumLoudness(listOf(measured(-20.0, 0.5f), unmeasurable))

        assertEquals(-20.0, album?.lufs ?: 0.0, TOLERANCE)
    }

    @Test
    fun `the gain brings the loudness to the ReplayGain reference of -18 LUFS`() {
        assertEquals(-5f, MeasuredLoudness(lufs = -13.0, peak = 1f).replayGainDb, 1e-6f)
        assertEquals(4.5f, MeasuredLoudness(lufs = -22.5, peak = 0.5f).replayGainDb, 1e-6f)
    }

    private companion object {
        const val RATE = 48_000
        const val TOLERANCE = 0.1
    }
}
