package dev.loklifay.kitsu.ui.screens.home.components

import java.time.DayOfWeek
import java.util.Calendar
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The listening calendar lines each day up with its weekday row, in the locale's week. */
class ActivityCalendarGridTest {

    @Test
    fun `a Russian week starts on Monday and a Wednesday lands in the third row`() {
        val wednesday = midnight(2026, Calendar.SEPTEMBER, 2)

        val grid = calendarGrid(listOf(wednesday), Locale.forLanguageTag("ru-RU"))

        assertEquals(DayOfWeek.MONDAY, grid.weekdays.first())
        assertEquals(DayOfWeek.SUNDAY, grid.weekdays.last())
        assertEquals(listOf(null, null, wednesday, null, null, null, null), grid.weeks.single())
    }

    @Test
    fun `an American week starts on Sunday`() {
        val sunday = midnight(2026, Calendar.SEPTEMBER, 6)

        val grid = calendarGrid(List(8) { sunday + it * DAY_MS }, Locale.US)

        assertEquals(DayOfWeek.SUNDAY, grid.weekdays.first())
        assertEquals(sunday, grid.weeks.first().first())
        assertEquals(2, grid.weeks.size)
        assertNull(grid.weeks.last().last())
    }

    private fun midnight(year: Int, month: Int, day: Int): Long = Calendar.getInstance().apply {
        clear()
        set(year, month, day)
    }.timeInMillis

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
