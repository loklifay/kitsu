package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The sinks analyse audio well before the speaker plays it, so what is shown is the frame for the
 * position playing now: never a newer one, never one of another track, never one long gone.
 */
class SpectrumFramesTest {

    private val frames = SpectrumFrames()
    private val bands = FloatArray(SpectrumFrames.BAND_COUNT)
    private val waveform = FloatArray(SpectrumFrames.WAVEFORM_SIZE)

    @Test
    fun `the frame playing now is chosen over the ones analysed ahead of it`() {
        write("1", positionUs = 1_000_000, bass = 0.1f)
        write("1", positionUs = 1_033_000, bass = 0.2f)
        write("1", positionUs = 1_500_000, bass = 0.9f)

        assertEquals(0.2f, frames.read("1", 1_040_000, bands, waveform))
    }

    @Test
    fun `another track's frames are not this one's`() {
        write("2", positionUs = 1_000_000, bass = 0.5f)

        assertNull(frames.read("1", 1_010_000, bands, waveform))
    }

    @Test
    fun `a frame older than the audio still sounding is dropped`() {
        write("1", positionUs = 1_000_000, bass = 0.5f)

        assertNull(frames.read("1", 1_400_000, bands, waveform))
    }

    @Test
    fun `the bands of the chosen frame are copied out`() {
        write("1", positionUs = 0, bass = 0f, level = 0.7f)

        frames.read("1", 10_000, bands, waveform)

        assertEquals(0.7f, bands[0])
    }

    private fun write(mediaId: String, positionUs: Long, bass: Float, level: Float = 0f) {
        frames.write(mediaId, positionUs, FloatArray(SpectrumFrames.BAND_COUNT) { level }, waveform, bass)
    }
}
