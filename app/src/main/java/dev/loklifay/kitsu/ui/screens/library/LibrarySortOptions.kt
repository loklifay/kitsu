package dev.loklifay.kitsu.ui.screens.library

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.AlbumSortMode
import dev.loklifay.kitsu.domain.model.ArtistSortMode
import dev.loklifay.kitsu.domain.model.ComposerSortMode
import dev.loklifay.kitsu.domain.model.FolderSortMode
import dev.loklifay.kitsu.domain.model.GenreSortMode
import dev.loklifay.kitsu.domain.model.LibrarySort
import dev.loklifay.kitsu.domain.model.SortDirection
import dev.loklifay.kitsu.domain.model.TrackGrouping
import dev.loklifay.kitsu.domain.model.TrackSortMode
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.screens.library.components.SortFilterSheet
import dev.loklifay.kitsu.ui.screens.library.components.SortOption

/** Each library tab's sort sheet: the modes with their icons, and the direction above them. */
@Composable
fun <M : Enum<M>> LibrarySortSheet(
    sort: LibrarySort<M>,
    options: List<SortOption<M>>,
    onSort: (M, SortDirection?) -> Unit,
    onDismiss: () -> Unit,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    SortFilterSheet(
        title = stringResource(R.string.sort_by),
        options = options,
        selectedMode = sort.mode,
        // A newly picked mode starts in its own direction: newest first, A to Z.
        onSelect = { mode -> onSort(mode, null) },
        onDismiss = onDismiss,
        direction = sort.direction,
        onDirectionChange = { direction -> onSort(sort.mode, direction) },
        extraContent = extraContent,
    )
}

@Composable
fun trackSortOptions(): List<SortOption<TrackSortMode>> = TrackSortMode.entries.map { mode ->
    SortOption(
        mode,
        stringResource(
            when (mode) {
                TrackSortMode.TITLE -> R.string.sort_title
                TrackSortMode.ARTIST -> R.string.sort_artist
                TrackSortMode.ALBUM -> R.string.sort_album
                TrackSortMode.DATE_ADDED -> R.string.sort_date_added
                TrackSortMode.DURATION -> R.string.sort_duration
                TrackSortMode.PLAY_COUNT -> R.string.sort_play_count
                TrackSortMode.YEAR -> R.string.sort_year
            },
        ),
        sortIcon(mode),
    )
}

@Composable
fun albumSortOptions(): List<SortOption<AlbumSortMode>> = AlbumSortMode.entries.map { mode ->
    SortOption(
        mode,
        stringResource(
            when (mode) {
                AlbumSortMode.NAME -> R.string.sort_name
                AlbumSortMode.ARTIST -> R.string.sort_artist
                AlbumSortMode.YEAR -> R.string.sort_year
                AlbumSortMode.TRACK_COUNT -> R.string.sort_track_count
                AlbumSortMode.DATE_ADDED -> R.string.sort_date_added
            },
        ),
        sortIcon(mode),
    )
}

@Composable
fun artistSortOptions(): List<SortOption<ArtistSortMode>> = ArtistSortMode.entries.map { mode ->
    SortOption(
        mode,
        stringResource(
            when (mode) {
                ArtistSortMode.NAME -> R.string.sort_name
                ArtistSortMode.TRACK_COUNT -> R.string.sort_track_count
                ArtistSortMode.ALBUM_COUNT -> R.string.sort_album_count
            },
        ),
        sortIcon(mode),
    )
}

@Composable
fun folderSortOptions(): List<SortOption<FolderSortMode>> = FolderSortMode.entries.map { mode ->
    SortOption(
        mode,
        stringResource(
            when (mode) {
                FolderSortMode.NAME -> R.string.sort_name
                FolderSortMode.DATE -> R.string.sort_date_modified
                FolderSortMode.TRACK_COUNT -> R.string.sort_track_count
            },
        ),
        sortIcon(mode),
    )
}

@Composable
fun composerSortOptions(): List<SortOption<ComposerSortMode>> = ComposerSortMode.entries.map { mode ->
    SortOption(
        mode,
        stringResource(if (mode == ComposerSortMode.NAME) R.string.sort_name else R.string.sort_track_count),
        sortIcon(mode),
    )
}

@Composable
fun genreSortOptions(): List<SortOption<GenreSortMode>> = GenreSortMode.entries.map { mode ->
    SortOption(
        mode,
        stringResource(if (mode == GenreSortMode.NAME) R.string.sort_name else R.string.sort_track_count),
        sortIcon(mode),
    )
}

/** The glyph of a sort mode, in its sheet and on the button that opens it. */
@DrawableRes
fun sortIcon(mode: Enum<*>): Int = when (mode) {
    TrackSortMode.ARTIST, AlbumSortMode.ARTIST -> Lucide.drawable.lucide_ic_user

    TrackSortMode.ALBUM -> Lucide.drawable.lucide_ic_disc_3

    TrackSortMode.DATE_ADDED, AlbumSortMode.DATE_ADDED -> Lucide.drawable.lucide_ic_calendar_plus

    TrackSortMode.DURATION -> Lucide.drawable.lucide_ic_timer

    TrackSortMode.PLAY_COUNT -> Lucide.drawable.lucide_ic_trending_up

    TrackSortMode.YEAR, AlbumSortMode.YEAR -> Lucide.drawable.lucide_ic_calendar

    AlbumSortMode.TRACK_COUNT, ArtistSortMode.TRACK_COUNT, FolderSortMode.TRACK_COUNT, GenreSortMode.TRACK_COUNT ->
        Lucide.drawable.lucide_ic_hash

    ComposerSortMode.TRACK_COUNT -> Lucide.drawable.lucide_ic_hash

    ArtistSortMode.ALBUM_COUNT -> Lucide.drawable.lucide_ic_disc_3

    FolderSortMode.DATE -> Lucide.drawable.lucide_ic_calendar_clock

    else -> Lucide.drawable.lucide_ic_arrow_down_a_z
}

@DrawableRes
fun groupingIcon(grouping: TrackGrouping): Int = when (grouping) {
    TrackGrouping.ARTIST -> Lucide.drawable.lucide_ic_user
    TrackGrouping.ALBUM -> Lucide.drawable.lucide_ic_disc_3
    TrackGrouping.YEAR -> Lucide.drawable.lucide_ic_calendar
    TrackGrouping.GENRE -> Lucide.drawable.lucide_ic_shapes
    TrackGrouping.COMPOSER -> Lucide.drawable.lucide_ic_feather
}

/** Chips under the track sorts: none, or one of the ways to cut the list into runs. */
@Composable
fun GroupingChips(selected: TrackGrouping?, onSelect: (TrackGrouping?) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        GroupLabel(stringResource(R.string.library_grouping), modifier = Modifier.padding(bottom = 8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            KitsuChip(
                label = stringResource(R.string.grouping_none),
                selected = selected == null,
                onClick = { onSelect(null) },
                icon = Lucide.drawable.lucide_ic_list,
                role = Role.RadioButton,
            )
            TrackGrouping.entries.forEach { grouping ->
                KitsuChip(
                    label = stringResource(
                        when (grouping) {
                            TrackGrouping.ARTIST -> R.string.sort_artist
                            TrackGrouping.ALBUM -> R.string.sort_album
                            TrackGrouping.YEAR -> R.string.sort_year
                            TrackGrouping.GENRE -> R.string.tag_editor_genre
                            TrackGrouping.COMPOSER -> R.string.tag_composer
                        },
                    ),
                    selected = selected == grouping,
                    onClick = { onSelect(grouping) },
                    icon = groupingIcon(grouping),
                    role = Role.RadioButton,
                )
            }
        }
    }
}
