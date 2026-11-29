package dev.loklifay.kitsu.ui.screens.search.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import dev.loklifay.kitsu.domain.service.SearchFilter
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.util.formatDuration

/** Which kind of result to show: one pill per kind, each with its glyph, exactly one picked. */
@Composable
fun SearchFilterChips(
    selectedFilter: SearchFilter,
    onFilterSelect: (SearchFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SearchFilter.entries.forEach { filter ->
            KitsuChip(
                label = filterLabel(filter),
                selected = selectedFilter == filter,
                onClick = { onFilterSelect(filter) },
                icon = filterIcon(filter),
                role = Role.RadioButton,
            )
        }
    }
}

/** The advanced filters in force, each a pill whose "×" takes it off. */
@Composable
fun ActiveFilterPills(
    filters: AdvancedSearchFilters,
    onChange: (AdvancedSearchFilters) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        filters.genres.sorted().forEach { genre ->
            KitsuChip(
                label = genre,
                selected = true,
                onClick = {},
                icon = Lucide.drawable.lucide_ic_guitar,
                onRemove = { onChange(filters.copy(genres = filters.genres - genre)) },
                role = Role.Button,
            )
        }
        filters.yearRange?.let { years ->
            KitsuChip(
                label = if (years.first == years.last) "${years.first}" else "${years.first}–${years.last}",
                selected = true,
                onClick = {},
                icon = Lucide.drawable.lucide_ic_calendar,
                onRemove = { onChange(filters.copy(yearRange = null)) },
                role = Role.Button,
            )
        }
        filters.durationRangeMs?.let { range ->
            val upper = if (range.last == Long.MAX_VALUE) "∞" else range.last.formatDuration()
            KitsuChip(
                label = "${range.first.formatDuration()}–$upper",
                selected = true,
                onClick = {},
                icon = Lucide.drawable.lucide_ic_clock,
                onRemove = { onChange(filters.copy(durationRangeMs = null)) },
                role = Role.Button,
            )
        }
    }
}

@Composable
private fun filterLabel(filter: SearchFilter): String = stringResource(
    when (filter) {
        SearchFilter.ALL -> R.string.search_filter_all
        SearchFilter.TRACKS -> R.string.tab_tracks
        SearchFilter.ALBUMS -> R.string.tab_albums
        SearchFilter.ARTISTS -> R.string.tab_artists
        SearchFilter.PLAYLISTS -> R.string.nav_playlists
        SearchFilter.FOLDERS -> R.string.tab_folders
        SearchFilter.LYRICS -> R.string.search_filter_lyrics
    },
)

@DrawableRes
private fun filterIcon(filter: SearchFilter): Int = when (filter) {
    SearchFilter.ALL -> Lucide.drawable.lucide_ic_search
    SearchFilter.TRACKS -> Lucide.drawable.lucide_ic_music
    SearchFilter.ALBUMS -> Lucide.drawable.lucide_ic_disc_3
    SearchFilter.ARTISTS -> Lucide.drawable.lucide_ic_user
    SearchFilter.PLAYLISTS -> Lucide.drawable.lucide_ic_list_music
    SearchFilter.FOLDERS -> Lucide.drawable.lucide_ic_folder
    SearchFilter.LYRICS -> Lucide.drawable.lucide_ic_mic_vocal
}
