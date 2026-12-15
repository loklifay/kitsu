package dev.loklifay.kitsu.ui.viewmodels

import app.cash.turbine.test
import dev.loklifay.kitsu.data.local.dao.PlayInstant
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WeeklyListeningStatsTest {

    @Test
    fun `the week moves on at midnight while the card is open`() = runTest {
        val evening = ZonedDateTime.parse("2026-06-14T23:50:00Z")
        val days = MutableStateFlow(evening)
        val play = PlayInstant(playedAt = evening.toInstant().toEpochMilli(), durationPlayed = 60_000L)

        weeklyListeningStats({ days }) { _, _ -> flowOf(listOf(play)) }.test {
            assertEquals(listOf(0, 0, 0, 0, 0, 0, 1), awaitItem().playCounts)

            days.value = evening.plusMinutes(10)
            assertEquals(listOf(0, 0, 0, 0, 0, 1, 0), awaitItem().playCounts)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
