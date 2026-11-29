package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * The progress bar spans what plays, and skip-silence ends a track before its file does, so a
 * waveform drawn to the end of the file would run ahead of the position by the silence it cut.
 */
class PlayableWaveformTest {

    private val waveform = FloatArray(100) { 1f }

    private fun state(playableMs: Long, fileMs: Long = 240_000L) = PlaybackState(
        currentTrack = Track(
            id = 1,
            title = "Numb",
            artist = "Linkin Park",
            duration = fileMs,
            filePath = "/music/numb.mp3",
            fileName = "numb.mp3",
            fileSize = 0L,
        ),
        durationMs = playableMs,
    )

    @Test
    fun `a trimmed track keeps only the part of the waveform that plays`() {
        val fraction = playableFraction(state(playableMs = 180_000L))

        assertEquals(0.75f, fraction)
        assertEquals(75, waveform.playablePart(fraction).size)
    }

    @Test
    fun `a track that plays in full keeps the waveform it was given`() {
        val fraction = playableFraction(state(playableMs = 240_000L))

        assertEquals(1f, fraction)
        assertSame(waveform, waveform.playablePart(fraction))
    }

    /** A queue restored into an idle player reports no length at all until the first play. */
    @Test
    fun `a length the player does not know yet crops nothing`() {
        assertEquals(1f, playableFraction(state(playableMs = 0L)))
    }

    @Test
    fun `a player length past the end of the file crops nothing`() {
        assertEquals(1f, playableFraction(state(playableMs = 260_000L)))
    }

    @Test
    fun `a stream, whose file has no length, crops nothing`() {
        assertEquals(1f, playableFraction(state(playableMs = 60_000L, fileMs = 0L)))
    }
}
