package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.service.SleepTimerMode
import dev.loklifay.kitsu.domain.service.SleepTimerState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The player reads the timer through this badge instead of the state that ticks every second, so
 * it must change only when the minute or the track count does — and never read "0" while running.
 */
class TimerBadgeTest {

    private fun countdown(remainingMs: Long) = SleepTimerState(
        isActive = true,
        mode = SleepTimerMode.COUNTDOWN,
        totalMs = 3_600_000,
        remainingMs = remainingMs,
    )

    @Test
    fun `no timer, no badge`() {
        assertNull(timerBadgeOf(SleepTimerState()))
    }

    @Test
    fun `a countdown shows whole minutes, rounded up`() {
        assertEquals(TimerBadge.Minutes(25), timerBadgeOf(countdown(24 * 60_000L + 1)))
        assertEquals(TimerBadge.Minutes(25), timerBadgeOf(countdown(25 * 60_000L)))
        assertEquals(TimerBadge.Minutes(1), timerBadgeOf(countdown(5_000)))
    }

    @Test
    fun `the seconds inside one minute do not change it`() {
        assertEquals(timerBadgeOf(countdown(599_000)), timerBadgeOf(countdown(541_000)))
    }

    @Test
    fun `a track count shows the tracks left`() {
        val state = SleepTimerState(isActive = true, mode = SleepTimerMode.AFTER_TRACKS, tracksRemaining = 3)

        assertEquals(TimerBadge.Tracks(3), timerBadgeOf(state))
    }
}
