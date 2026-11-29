package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A skip in the middle of a cover fade must start the next fade from whichever cover shows more. */
class HazeCrossfadeTest {

    @Test
    fun `a finished fade hands its cover over as the outgoing one`() {
        val crossfade = HazeCrossfade("first")
        crossfade.fadeFor("second", frames = 100)
        crossfade.fadeFor("third", frames = 0)

        assertEquals("second", crossfade.previous)
        assertEquals("third", crossfade.current)
        assertEquals(0f, crossfade.mix)
    }

    @Test
    fun `a skip past halfway fades out of the incoming cover`() {
        val crossfade = HazeCrossfade("first")
        crossfade.fadeFor("second", frames = 40)
        crossfade.fadeFor("third", frames = 0)

        assertEquals("second", crossfade.previous)
    }

    @Test
    fun `a skip before halfway keeps fading out of the old cover`() {
        val crossfade = HazeCrossfade("first")
        crossfade.fadeFor("second", frames = 3)
        crossfade.fadeFor("third", frames = 0)

        assertEquals("first", crossfade.previous)
        assertEquals("third", crossfade.current)
    }

    private fun HazeCrossfade<String>.fadeFor(next: String, frames: Int) = runBlocking(FrameClock(frames)) {
        launch { fadeTo(next, FADE_MS) }
    }

    /** Steps 16 ms a frame and cuts the fade off after [limit] frames, as the next track would. */
    private class FrameClock(private val limit: Int) : MonotonicFrameClock {
        private var frames = 0

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            if (frames == limit) throw CancellationException("the next cover arrived")
            frames++
            return onFrame(frames * FRAME_NANOS)
        }
    }

    private companion object {
        const val FADE_MS = 900
        const val FRAME_NANOS = 16_000_000L
    }
}
