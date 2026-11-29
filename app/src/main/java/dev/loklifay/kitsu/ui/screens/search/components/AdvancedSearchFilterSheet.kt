package dev.loklifay.kitsu.ui.screens.search.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import dev.loklifay.kitsu.domain.model.DurationScale
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.KitsuSwitch
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.clearTextTrailing
import dev.loklifay.kitsu.ui.components.common.holdsGestureOnceTaken
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.matchesFilter
import dev.loklifay.kitsu.ui.viewmodels.narrowedBy
import dev.loklifay.kitsu.util.formatDuration
import java.time.Year
import kotlinx.coroutines.delay

/** Genre, year and length filters, applied only on "Apply"; [countMatches] is null when there is no query to count. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdvancedSearchFilterSheet(
    currentFilters: AdvancedSearchFilters,
    genres: List<GenreWithCount>,
    yearBounds: IntRange?,
    onApply: (AdvancedSearchFilters) -> Unit,
    onDismiss: () -> Unit,
    countMatches: (suspend (AdvancedSearchFilters) -> Int)?,
) {
    val bounds = yearBounds?.takeIf { it.first < it.last } ?: (EARLIEST_YEAR..Year.now().value)
    var selectedGenres by remember { mutableStateOf(currentFilters.genres) }
    var genreQuery by remember { mutableStateOf("") }
    var yearEnabled by remember { mutableStateOf(currentFilters.yearRange != null) }
    var yearRange by remember {
        val low = (currentFilters.yearRange?.first ?: bounds.first).coerceIn(bounds)
        val high = (currentFilters.yearRange?.last ?: bounds.last).coerceIn(bounds)
        mutableStateOf(low..high)
    }
    var durationEnabled by remember { mutableStateOf(currentFilters.durationRangeMs != null) }
    var durationPositions by remember {
        val range = currentFilters.durationRangeMs
        val low = range?.let { DurationScale.positionOfMin((it.first / MILLIS_PER_SECOND).toInt()) } ?: 0
        val high = range?.let { rangeMs ->
            if (rangeMs.last == Long.MAX_VALUE) {
                DurationScale.NO_MAX
            } else {
                DurationScale.positionOfMax((rangeMs.last / MILLIS_PER_MINUTE).toInt())
            }
        } ?: DurationScale.NO_MAX
        mutableStateOf(low to high)
    }

    val draft = AdvancedSearchFilters(
        genres = selectedGenres,
        yearRange = yearRange.takeIf { yearEnabled },
        durationRangeMs = if (durationEnabled) durationPositions.toMillisRange() else null,
    )

    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetTitle(stringResource(R.string.search_filter_advanced))

            FilterSection(
                title = stringResource(R.string.search_filter_genres),
                icon = Lucide.drawable.lucide_ic_guitar,
            ) {
                if (genres.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_filter_no_genres),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (genres.size > GENRE_SEARCH_THRESHOLD) {
                        KitsuTextField(
                            value = genreQuery,
                            onValueChange = { genreQuery = it },
                            placeholder = stringResource(R.string.search_filter_genre_hint),
                            leadingIcon = lucide(Lucide.drawable.lucide_ic_search),
                            trailingIcon = clearTextTrailing(genreQuery) { genreQuery = "" },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Picked genres stay in view while the list is narrowed to find another.
                        val shown = genres.narrowedBy(genreQuery) { genre, query ->
                            genre.genre in selectedGenres || genre.matchesFilter(query)
                        }
                        shown.forEach { genre ->
                            val isSelected = genre.genre in selectedGenres
                            KitsuChip(
                                label = "${genre.genre} · ${genre.trackCount}",
                                selected = isSelected,
                                onClick = {
                                    selectedGenres = if (isSelected) {
                                        selectedGenres - genre.genre
                                    } else {
                                        selectedGenres + genre.genre
                                    }
                                },
                            )
                        }
                    }
                }
            }

            FilterSection(
                title = stringResource(R.string.search_filter_year_range),
                icon = Lucide.drawable.lucide_ic_calendar,
                enabled = yearEnabled,
                onEnabledChange = { yearEnabled = it },
                value = "${yearRange.first} – ${yearRange.last}",
            ) {
                RangeSlider(
                    value = yearRange.first.toFloat()..yearRange.last.toFloat(),
                    onValueChange = { range -> yearRange = range.start.toInt()..range.endInclusive.toInt() },
                    valueRange = bounds.first.toFloat()..bounds.last.toFloat(),
                    steps = (bounds.last - bounds.first - 1).coerceAtLeast(0),
                    modifier = Modifier
                        .fillMaxWidth()
                        .holdsGestureOnceTaken(),
                )
            }

            FilterSection(
                title = stringResource(R.string.search_filter_duration_range),
                icon = Lucide.drawable.lucide_ic_clock,
                enabled = durationEnabled,
                onEnabledChange = { durationEnabled = it },
                value = durationLabel(durationPositions),
            ) {
                RangeSlider(
                    value = durationPositions.first.toFloat()..durationPositions.second.toFloat(),
                    onValueChange = { range ->
                        val min = DurationScale.snapMin(range.start)
                        val max = DurationScale.snapMax(range.endInclusive).coerceAtLeast(min + 1)
                        durationPositions = min to DurationScale.snapMax(max.toFloat())
                    },
                    valueRange = 0f..DurationScale.NO_MAX.toFloat(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .holdsGestureOnceTaken(),
                )
            }

            MatchCount(draft = draft, countMatches = countMatches)

            DialogActionRow(
                confirm = DialogAction(
                    stringResource(R.string.search_filter_apply),
                    icon = Lucide.drawable.lucide_ic_check,
                ) {
                    onApply(draft)
                    onDismiss()
                },
                dismiss = DialogAction(
                    label = stringResource(R.string.search_filter_clear),
                    enabled = draft.isActive,
                    icon = Lucide.drawable.lucide_ic_funnel_x,
                ) {
                    selectedGenres = emptySet()
                    yearEnabled = false
                    durationEnabled = false
                },
            )
        }
    }
}

/** A group of the sheet: an icon and a title, a switch when it can be turned off, and its control. */
@Composable
private fun FilterSection(
    title: String,
    icon: Int,
    enabled: Boolean = true,
    onEnabledChange: ((Boolean) -> Unit)? = null,
    value: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XL),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(modifier = Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = lucide(icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, style = MaterialTheme.typography.titleSmall)
                    if (value != null && enabled && onEnabledChange != null) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (onEnabledChange != null) {
                    KitsuSwitch(checked = enabled, onCheckedChange = onEnabledChange)
                }
            }
            AnimatedVisibility(visible = enabled) {
                Column(modifier = Modifier.padding(top = 8.dp), content = content)
            }
        }
    }
}

/** "Will find N tracks", recounted a moment after the filters stop changing. */
@Composable
private fun MatchCount(draft: AdvancedSearchFilters, countMatches: (suspend (AdvancedSearchFilters) -> Int)?) {
    if (countMatches == null) {
        Text(
            text = stringResource(R.string.search_filter_apply_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        return
    }
    var count by remember { mutableStateOf<Int?>(null) }
    val counter by rememberUpdatedState(countMatches)
    LaunchedEffect(draft) {
        delay(COUNT_DEBOUNCE_MS)
        count = counter(draft)
    }
    val shown = count
    Text(
        text = if (shown == null) {
            stringResource(R.string.search_filter_counting)
        } else {
            pluralStringResource(R.plurals.search_filter_will_find, shown, shown)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = if (shown == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun durationLabel(positions: Pair<Int, Int>): String {
    val low = (DurationScale.minSecondsAt(positions.first) * MILLIS_PER_SECOND).formatDuration()
    val high = DurationScale.secondsAt(positions.second)?.let { (it * MILLIS_PER_SECOND).formatDuration() }
        ?: stringResource(R.string.search_filter_no_limit)
    return "$low – $high"
}

private fun Pair<Int, Int>.toMillisRange(): LongRange {
    val low = DurationScale.minSecondsAt(first) * MILLIS_PER_SECOND
    val high = DurationScale.secondsAt(second)?.let { it * MILLIS_PER_SECOND } ?: Long.MAX_VALUE
    return low..high
}

/** Recorded music older than this is rare enough that the slider would spend its travel on it. */
private const val EARLIEST_YEAR = 1950
private const val GENRE_SEARCH_THRESHOLD = 12
private const val COUNT_DEBOUNCE_MS = 250L
private const val MILLIS_PER_SECOND = 1000L
private const val MILLIS_PER_MINUTE = 60_000L
