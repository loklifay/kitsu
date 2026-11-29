package dev.loklifay.kitsu.service.playback

import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The focus duck, the crossfade and the volume a controller asked for (the sleep timer's fade) are
 * three owners of one number. Mixed in one place, none of them can undo another.
 */
class PlaybackVolumeTest {

    private val primary = mockk<ExoPlayer>(relaxed = true)
    private val incoming = mockk<ExoPlayer>(relaxed = true)
    private val volume = PlaybackVolume().apply { bind(primary) }

    @Test
    fun `a duck during a fade keeps both`() {
        volume.startCrossfade(incoming)
        volume.crossfadeStep(outgoing = 0.5f, incoming = 0.5f)

        volume.duck(true)

        verify { primary.volume = 0.1f }
        verify { incoming.volume = 0.1f }
    }

    @Test
    fun `the end of a fade restores the duck, not full volume`() {
        val written = mutableListOf<Float>()
        every { primary.volume = capture(written) } returns Unit
        volume.duck(true)
        volume.startCrossfade(incoming)
        volume.crossfadeStep(outgoing = 0f, incoming = 1f)

        volume.endCrossfade()

        assertEquals(0.2f, written.last())
    }
}
