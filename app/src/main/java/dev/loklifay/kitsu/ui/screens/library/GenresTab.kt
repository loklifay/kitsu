package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.GenreIcon
import dev.loklifay.kitsu.ui.screens.library.components.IndexedListTab
import dev.loklifay.kitsu.ui.screens.library.components.NamedCountListItem
import dev.loklifay.kitsu.ui.screens.library.components.TabChrome
import dev.loklifay.kitsu.ui.screens.library.components.TabEmptiness

@Composable
fun GenresTab(
    genres: List<GenreWithCount>,
    onGenreClick: (String) -> Unit,
    onGenreMenu: (GenreWithCount) -> Unit,
    topPadding: Dp = 0.dp,
    /** Separate from [topPadding] so the rail follows the floating header without moving the list. */
    railTopPadding: Dp = topPadding,
    onAtTopChange: ((Boolean) -> Unit)? = null,
    alphabetBarMode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    onLetterChange: () -> Unit = {},
    sortedByName: Boolean = true,
    /** The list arrives filtered, so an empty one may mean "no matches" rather than "no genres". */
    searchActive: Boolean = false,
) {
    IndexedListTab(
        items = genres,
        key = { it.genre },
        contentType = "genre",
        railLabel = GenreWithCount::genre.takeIf { sortedByName },
        chrome = TabChrome(topPadding, railTopPadding, onAtTopChange, alphabetBarMode, onLetterChange),
        empty = TabEmptiness(Lucide.drawable.lucide_ic_shapes, R.string.empty_genres, searchActive),
    ) { genre ->
        NamedCountListItem(
            name = genre.genre,
            trackCount = genre.trackCount,
            onClick = { onGenreClick(genre.genre) },
            onMoreClick = { onGenreMenu(genre) },
            icon = remember(genre.genre) { GenreIcon.of(genre.genre).drawable },
        )
    }
}
