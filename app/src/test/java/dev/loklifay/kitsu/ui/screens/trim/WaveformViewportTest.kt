package dev.loklifay.kitsu.ui.screens.trim

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The editor's zoom: a pinch around a point keeps that point still, and nothing leaves the track. */
class WaveformViewportTest {

    private val whole = WaveformViewport.whole(DURATION)

    @Test
    fun `zooming keeps the moment under the fingers in place`() {
        val zoomed = whole.zoomed(factor = 4f, focusMs = 50_000, durationMs = DURATION)

        assertEquals(25_000L, zoomed.spanMs)
        assertEquals(0.5f, whole.xOf(50_000, 1f), 1e-4f)
        assertEquals(0.5f, zoomed.xOf(50_000, 1f), 1e-4f)
    }

    @Test
    fun `zoom stops at two seconds in and at the whole track out`() {
        assertEquals(WaveformViewport.MIN_SPAN_MS, whole.zoomed(1_000f, 10_000, DURATION).spanMs)
        assertEquals(whole, whole.zoomed(0.1f, 10_000, DURATION))
    }

    @Test
    fun `panning stops at either end`() {
        val zoomed = WaveformViewport(0, 10_000)

        assertEquals(0L, zoomed.panned(-5_000, DURATION).startMs)
        assertEquals(DURATION - 10_000, zoomed.panned(1_000_000, DURATION).startMs)
    }

    @Test
    fun `following brings a moment just into view`() {
        val zoomed = WaveformViewport(20_000, 10_000)

        assertEquals(zoomed, zoomed.following(25_000, DURATION))
        assertEquals(35_000L, zoomed.following(45_000, DURATION).startMs)
        assertEquals(5_000L, zoomed.following(5_000, DURATION).startMs)
    }

    private companion object {
        const val DURATION = 100_000L
    }
}
