package dev.loklifay.kitsu.service.playback.dsp

import kotlin.math.PI
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A tone lands in the band that holds its pitch, and nothing in the signal means nothing on the meter. */
class SpectrumAnalyzerTest {

    private val analyzer = SpectrumAnalyzer(SAMPLE_RATE)
    private val bands = FloatArray(SpectrumAnalyzer.BAND_COUNT)
    private val waveform = FloatArray(SpectrumAnalyzer.WAVEFORM_SIZE)

    @Test
    fun `a tone peaks in the band that holds its pitch`() {
        analyzer.analyze(tone(1_000.0, 0.5f), SpectrumAnalyzer.WINDOW, bands, waveform)

        val loudest = bands.indices.maxBy { bands[it] }
        val bandHz = SpectrumAnalyzer.bandEdgeHz(loudest)..SpectrumAnalyzer.bandEdgeHz(loudest + 1)
        assertTrue(1_000.0 in bandHz, "loudest band $loudest spans $bandHz")
    }

    @Test
    fun `silence reads as nothing at all`() {
        val bass = analyzer.analyze(FloatArray(SpectrumAnalyzer.WINDOW), SpectrumAnalyzer.WINDOW, bands, waveform)

        assertTrue(bands.all { it == 0f })
        assertEquals(0f, bass)
    }

    @Test
    fun `a kick drives the bass level and a cymbal does not`() {
        val kick = analyzer.analyze(tone(70.0, 0.5f), SpectrumAnalyzer.WINDOW, bands, waveform)
        val cymbal = analyzer.analyze(tone(8_000.0, 0.5f), SpectrumAnalyzer.WINDOW, bands, waveform)

        assertTrue(kick > 0.8f, "kick $kick")
        assertTrue(cymbal < 0.05f, "cymbal $cymbal")
    }

    @Test
    fun `the window is read across the end of the ring`() {
        val ring = tone(1_000.0, 0.5f)
        val wrapped = ring.copyOfRange(WRAP, ring.size) + ring.copyOfRange(0, WRAP)
        val straight = FloatArray(SpectrumAnalyzer.BAND_COUNT)

        analyzer.analyze(ring, SpectrumAnalyzer.WINDOW, straight, waveform)
        analyzer.analyze(wrapped, ring.size - WRAP, bands, waveform)

        straight.indices.forEach { assertEquals(straight[it], bands[it], TOLERANCE) }
    }

    @Test
    fun `the waveform is the window itself, thinned out`() {
        val ring = tone(100.0, 0.5f)

        analyzer.analyze(ring, SpectrumAnalyzer.WINDOW, bands, waveform)

        assertEquals(ring[8], waveform[1], TOLERANCE)
    }

    private fun tone(hz: Double, amplitude: Float) = FloatArray(SpectrumAnalyzer.WINDOW) {
        (amplitude * sin(2 * PI * hz * it / SAMPLE_RATE)).toFloat()
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val WRAP = 300
        const val TOLERANCE = 0.0001f
    }
}
