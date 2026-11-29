package dev.loklifay.kitsu.ui.screens.home.components

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The last [CALENDAR_DAYS] days as a week grid, each cell shaded by its plays against the busiest day.
 */
@Composable
fun ActivityCalendar(dayActivity: Map<Long, Int>, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    // Keyed on the data so the grid moves on after midnight.
    val grid = remember(dayActivity, locale) { calendarGrid(lastDayStarts(CALENDAR_DAYS), locale) }
    val maxCount = dayActivity.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val dayFormat = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale) }
    val primary = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(CELL_GAP)) {
                grid.weekdays.forEach { weekday ->
                    Box(modifier = Modifier.height(CELL), contentAlignment = Alignment.CenterStart) {
                        Text(
                            text = weekday.getDisplayName(TextStyle.SHORT, locale),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            grid.weeks.forEach { week ->
                Column(verticalArrangement = Arrangement.spacedBy(CELL_GAP)) {
                    week.forEach { day ->
                        if (day == null) {
                            Spacer(modifier = Modifier.size(CELL))
                        } else {
                            val count = dayActivity[day] ?: 0
                            val label = pluralStringResource(
                                R.plurals.home_calendar_day_plays,
                                count,
                                dayFormat.format(Date(day)),
                                count,
                            )
                            DayCell(
                                color = shade(count, maxCount, primary, empty),
                                selected = selectedDay == day,
                                description = label,
                                onClick = { selectedDay = if (selectedDay == day) null else day },
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(CELL_GAP))
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            val selected = selectedDay
            Text(
                text = if (selected == null) {
                    stringResource(R.string.home_calendar_hint)
                } else {
                    val count = dayActivity[selected] ?: 0
                    val date = dayFormat.format(Date(selected))
                    pluralStringResource(R.plurals.home_calendar_day_plays, count, date, count)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Legend(primary = primary, empty = empty)
        }
    }
}

@Composable
private fun DayCell(color: Color, selected: Boolean, description: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(KitsuRadius.S)
    Box(
        modifier = Modifier
            .size(CELL)
            .clip(shape)
            .background(color)
            .then(
                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, shape) else Modifier,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = description
                this.selected = selected
            },
    )
}

@Composable
private fun Legend(primary: Color, empty: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = stringResource(R.string.home_calendar_less),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LEGEND_STEPS.forEach { step ->
            Box(
                modifier = Modifier
                    .size(LEGEND_CELL)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (step == 0f) empty else primary.copy(alpha = MIN_ALPHA + step * (1f - MIN_ALPHA))),
            )
        }
        Text(
            text = stringResource(R.string.home_calendar_more),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun shade(count: Int, maxCount: Int, primary: Color, empty: Color): Color =
    if (count <= 0) empty else primary.copy(alpha = MIN_ALPHA + count.toFloat() / maxCount * (1f - MIN_ALPHA))

/** [weeks] are columns of the grid, each holding one day per entry of [weekdays], null where the range has none. */
internal class CalendarGrid(val weekdays: List<DayOfWeek>, val weeks: List<List<Long?>>)

/**
 * Lays [days] (local midnights, oldest first) into week columns starting on the locale's first
 * weekday, padding the first and last column with nulls.
 */
internal fun calendarGrid(days: List<Long>, locale: Locale): CalendarGrid {
    val calendar = Calendar.getInstance(locale)
    val firstWeekday = calendar.firstDayOfWeek
    val weekdays = List(DAYS_PER_WEEK) { DayOfWeek.of(isoDay(Math.floorMod(firstWeekday - 1 + it, DAYS_PER_WEEK) + 1)) }
    if (days.isEmpty()) return CalendarGrid(weekdays, emptyList())
    calendar.timeInMillis = days.first()
    val lead = Math.floorMod(calendar.get(Calendar.DAY_OF_WEEK) - firstWeekday, DAYS_PER_WEEK)
    val cells: List<Long?> = List(lead) { null } + days
    val weeks = cells.chunked(DAYS_PER_WEEK).map { week -> week + List(DAYS_PER_WEEK - week.size) { null } }
    return CalendarGrid(weekdays, weeks)
}

/** `Calendar` counts Sunday as 1, `DayOfWeek` Monday as 1. */
private fun isoDay(calendarDay: Int): Int = if (calendarDay == Calendar.SUNDAY) DAYS_PER_WEEK else calendarDay - 1

/**
 * Local midnights of the last [count] days, oldest first, stepped by the calendar as the view model keys them;
 * a daylight-saving day does not shift earlier cells.
 */
private fun lastDayStarts(count: Int): List<Long> {
    val calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, -(count - 1))
    }
    return List(count) {
        calendar.timeInMillis.also { calendar.add(Calendar.DAY_OF_YEAR, 1) }
    }
}

private const val CALENDAR_DAYS = 30
private const val DAYS_PER_WEEK = 7
private const val MIN_ALPHA = 0.2f
private val LEGEND_STEPS = listOf(0f, 0.33f, 0.66f, 1f)
private val CELL = 22.dp
private val CELL_GAP = 4.dp
private val LEGEND_CELL = 10.dp
