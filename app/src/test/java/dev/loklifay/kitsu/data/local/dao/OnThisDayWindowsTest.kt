package dev.loklifay.kitsu.data.local.dao

import java.time.LocalDate
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Windows are built in Kotlin: `strftime(…, 'localtime')` would use the C library's time zone and skip the `played_at`
 * index. One per year, a real local day long across DST, nothing on or after today.
 */
class OnThisDayWindowsTest {

    private val berlin = ZoneId.of("Europe/Berlin")

    private fun startOfDay(year: Int, month: Int, day: Int, zone: ZoneId = berlin): Long =
        LocalDate.of(year, month, day).atStartOfDay(zone).toInstant().toEpochMilli()

    @Test
    fun `one window per year the history spans`() {
        val windows = dayWindows(
            month = 6,
            day = 14,
            fromMs = startOfDay(2022, 1, 1),
            untilMs = startOfDay(2026, 6, 14),
            zone = berlin,
        )

        assertEquals(4, windows.size)
        assertEquals(startOfDay(2022, 6, 14), windows.first().first)
        assertEquals(startOfDay(2025, 6, 14), windows.last().first)
    }

    @Test
    fun `today is left out, so a play from this morning is not "on this day"`() {
        val todayStart = startOfDay(2026, 6, 14)
        val windows = dayWindows(6, 14, startOfDay(2026, 1, 1), todayStart, berlin)

        assertTrue(windows.isEmpty())
    }

    @Test
    fun `a window is a whole local day, however long the clock made it`() {
        // 2025-03-30 is the spring-forward day in Berlin: 23 hours, not 24.
        val windows = dayWindows(3, 30, startOfDay(2025, 1, 1), startOfDay(2026, 1, 1), berlin)

        val window = windows.single()
        assertEquals(startOfDay(2025, 3, 30), window.first)
        assertEquals(startOfDay(2025, 3, 31) - 1, window.last)
        assertEquals(23 * 60 * 60 * 1000L, window.last - window.first + 1)
    }

    @Test
    fun `29 February exists only in the years that have it`() {
        val windows = dayWindows(2, 29, startOfDay(2023, 1, 1), startOfDay(2026, 1, 1), berlin)

        assertEquals(1, windows.size)
        assertEquals(startOfDay(2024, 2, 29), windows.single().first)
    }

    @Test
    fun `the zone decides where the day starts`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val windows = dayWindows(6, 14, startOfDay(2025, 1, 1, tokyo), startOfDay(2026, 1, 1, tokyo), tokyo)

        assertEquals(startOfDay(2025, 6, 14, tokyo), windows.single().first)
    }
}
