package dev.loklifay.kitsu.service.playback

import dev.loklifay.kitsu.data.datastore.PrivacyPreferences
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * What playback is allowed to write down. The privacy switches are answered here, before a row is
 * ever written: history and statistics are separate settings, and private mode overrides both.
 */
class PlaybackTelemetryRulesTest {

    private val tenMinutes = 600_000L

    @Test
    fun `position memory off never stores a resume point`() {
        assertFalse(PlaybackTelemetry.remembersPosition(-1, tenMinutes))
    }

    @Test
    fun `position memory for all tracks stores even a short one`() {
        assertTrue(PlaybackTelemetry.remembersPosition(0, 30_000L))
    }

    @Test
    fun `a minute threshold takes tracks strictly longer than it`() {
        assertTrue(PlaybackTelemetry.remembersPosition(5, tenMinutes))
        assertFalse(PlaybackTelemetry.remembersPosition(10, tenMinutes))
    }

    /**
     * A track that stopped at its own end must not remember that spot: restoring it would seek to
     * the duration, end again, and write the same position straight back.
     */
    @Test
    fun `the last seconds of a track are not a resume point`() {
        assertTrue(PlaybackTelemetry.isAtEndOfTrack(positionMs = 299_000L, durationMs = 300_000L))
        assertFalse(PlaybackTelemetry.isAtEndOfTrack(positionMs = 294_000L, durationMs = 300_000L))
    }

    @Test
    fun `an unknown duration cannot put the position at the end`() {
        assertFalse(PlaybackTelemetry.isAtEndOfTrack(positionMs = 42_000L, durationMs = 0L))
    }

    @Test
    fun `private mode silences history and statistics alike`() {
        val privateMode = PrivacyPreferences(privateMode = true, saveHistory = true, saveStatistics = true)

        assertFalse(PlaybackTelemetry.recordsHistory(privateMode))
        assertFalse(PlaybackTelemetry.recordsStatistics(privateMode))
    }

    @Test
    fun `history and statistics are separate switches`() {
        val historyOnly = PrivacyPreferences(privateMode = false, saveHistory = true, saveStatistics = false)

        assertTrue(PlaybackTelemetry.recordsHistory(historyOnly))
        assertFalse(PlaybackTelemetry.recordsStatistics(historyOnly))
    }
}
