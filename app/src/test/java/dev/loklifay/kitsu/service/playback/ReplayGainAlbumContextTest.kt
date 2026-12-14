package dev.loklifay.kitsu.service.playback

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ReplayGainAlbumContextTest {

    @Test
    fun `a track beside one from its album takes album gain`() {
        val queue = listOf("a1" to 1L, "a2" to 1L, "b1" to 2L, "c1" to 3L, "c2" to 3L, "c3" to 3L)

        assertEquals(setOf("a1", "a2", "c1", "c2", "c3"), albumContext(queue))
    }

    @Test
    fun `a single track from an album between others stays on track gain`() {
        val queue = listOf("a1" to 1L, "b1" to 2L, "a2" to 1L)

        assertEquals(emptySet<String>(), albumContext(queue))
    }

    @Test
    fun `a track queued twice takes album gain only beside its album`() {
        val queue = listOf(1L, 1L, 2L, 1L, 3L).mapIndexed { entry, albumId -> entry to albumId }

        assertEquals(setOf(0, 1), albumContext(queue))
    }

    @Test
    fun `tracks without an album never group`() {
        val queue = listOf<Pair<String, Long?>>("x" to null, "y" to null)

        assertEquals(emptySet<String>(), albumContext(queue))
    }
}
