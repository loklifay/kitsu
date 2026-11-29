package dev.loklifay.kitsu.service.playback.dsp

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A started sink whose position does not move is reported once per stall; a paused one never is. */
class StallWatchTest {

    private var now = 0L
    private val watch = StallWatch(stallMs = 2_000L, clock = { now })

    @Test
    fun `a position still for the whole threshold while playing is reported once`() {
        watch.play()
        assertFalse(watch.stalled(1_000L))

        now = 1_999L
        assertFalse(watch.stalled(1_000L))
        now = 2_000L
        assertTrue(watch.stalled(1_000L))
        now = 5_000L
        assertFalse(watch.stalled(1_000L))
    }

    @Test
    fun `a moving position starts the wait over`() {
        watch.play()
        now = 1_500L
        watch.stalled(1_000L)
        now = 1_600L
        watch.stalled(2_000L)

        now = 3_000L
        assertFalse(watch.stalled(2_000L))
    }

    @Test
    fun `a paused sink is never reported`() {
        watch.play()
        watch.pause()

        now = 10_000L
        assertFalse(watch.stalled(1_000L))
    }

    @Test
    fun `a sink that never gets its first buffer after a flush is reported too`() {
        watch.play()
        watch.flush()

        now = 2_000L
        assertTrue(watch.stalled(Long.MIN_VALUE))
    }
}
