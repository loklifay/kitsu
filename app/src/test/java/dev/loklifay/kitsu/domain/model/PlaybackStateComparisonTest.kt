package dev.loklifay.kitsu.domain.model

import java.lang.reflect.Modifier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** `uiState` skips the position tick with a hand-written comparison, which is only as good as its field list. */
class PlaybackStateComparisonTest {

    private val base = PlaybackState()

    private val track = Track(
        id = 1,
        title = "Nightcall",
        artist = "Kavinsky",
        duration = 0L,
        filePath = "/music/nightcall.mp3",
        fileName = "nightcall.mp3",
        fileSize = 0L,
    )

    @Test
    fun `a position tick alone is not a change`() {
        val ticked = base.copy(positionMs = 4_000L, bufferedPositionMs = 9_000L)

        assertTrue(equalApartFromPosition(base, ticked))
    }

    @Test
    fun `anything else is`() {
        val changes = mapOf(
            "playbackStatus" to base.copy(playbackStatus = PlaybackStatus.PLAYING),
            "currentTrack" to base.copy(currentTrack = track),
            "currentIndex" to base.copy(currentIndex = 1),
            "durationMs" to base.copy(durationMs = 1L),
            "shuffleEnabled" to base.copy(shuffleEnabled = true),
            "repeatMode" to base.copy(repeatMode = RepeatMode.ONE),
            "queueSize" to base.copy(queueSize = 1),
            "queueVersion" to base.copy(queueVersion = 1),
            "trackTransitions" to base.copy(trackTransitions = 1),
            "queueEnds" to base.copy(queueEnds = 1),
            "playbackSpeed" to base.copy(playbackSpeed = 1.5f),
            "playbackPitch" to base.copy(playbackPitch = 1.5f),
        )

        val missed = changes.filterValues { equalApartFromPosition(base, it) }.keys
        assertTrue(missed.isEmpty(), "the player would never see these change: $missed")
    }

    @Test
    fun `a field added to the state has to be added to the comparison`() {
        // Statics are not state: the Compose compiler adds `$stable` to every stable class.
        val fields = PlaybackState::class.java.declaredFields
            .filterNot { it.isSynthetic || Modifier.isStatic(it.modifiers) }
            .map { it.name }
            .toSet()

        assertEquals(COMPARED + IGNORED, fields)
    }

    @Test
    fun `the same state is the same state`() {
        assertTrue(equalApartFromPosition(base, base))
        assertFalse(equalApartFromPosition(base, base.copy(currentTrack = track)))
    }

    private companion object {
        val COMPARED = setOf(
            "playbackStatus",
            "currentTrack",
            "currentIndex",
            "durationMs",
            "shuffleEnabled",
            "repeatMode",
            "queueSize",
            "queueVersion",
            "trackTransitions",
            "queueEnds",
            "playbackSpeed",
            "playbackPitch",
        )

        /** The two the tick moves, which the comparison must ignore. */
        val IGNORED = setOf("positionMs", "bufferedPositionMs")
    }
}
