package dev.loklifay.kitsu.ui.screens.settings.components

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The previews feed these straight into the real visualiser, which expects what the capture produces. */
class SyntheticAudioTest {

    private val moments = (0 until 600).map { it * 0.037f }

    @Test
    fun `band levels stay within the capture's range`() {
        moments.forEach { seconds ->
            syntheticSpectrum(seconds, 32).forEach { assertTrue(it in 0f..1f, "level $it at $seconds s") }
        }
    }

    @Test
    fun `the low end is louder than the top, as in music`() {
        val bands = moments.map { syntheticSpectrum(it, 32) }
        val low = bands.map { it.take(4).average() }.average()
        val high = bands.map { it.takeLast(4).average() }.average()
        assertTrue(low > high * 2, "low $low, high $high")
    }

    @Test
    fun `the waveform stays within a signed unit`() {
        moments.forEach { seconds ->
            syntheticWave(seconds, 256).forEach { assertTrue(it in -1f..1f, "sample $it at $seconds s") }
        }
    }
}
