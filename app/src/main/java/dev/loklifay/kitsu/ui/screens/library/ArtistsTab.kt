package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.ArtistListItem
import dev.loklifay.kitsu.ui.screens.library.components.IndexedListTab
import dev.loklifay.kitsu.ui.screens.library.components.TabChrome
import dev.loklifay.kitsu.ui.screens.library.components.TabEmptiness

@Composable
fun ArtistsTab(
    artists: List<Artist>,
    onArtistClick: (Artist) -> Unit,
    onArtistLongClick: (Artist) -> Unit = {},
    topPadding: Dp = 0.dp,
    /** Separate from [topPadding] so the rail follows the floating header without moving the list. */
    railTopPadding: Dp = topPadding,
    onAtTopChange: ((Boolean) -> Unit)? = null,
    alphabetBarMode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    onLetterChange: () -> Unit = {},
    sortedByName: Boolean = true,
    /** The list is already narrowed by a query, so an empty one means no match, not no library. */
    searchActive: Boolean = false,
) {
    IndexedListTab(
        items = artists,
        key = { it.id },
        contentType = "artist",
        railLabel = { artist: Artist -> artist.sortName ?: artist.name }.takeIf { sortedByName },
        chrome = TabChrome(topPadding, railTopPadding, onAtTopChange, alphabetBarMode, onLetterChange),
        empty = TabEmptiness(Lucide.drawable.lucide_ic_users, R.string.empty_artists, searchActive),
    ) { artist ->
        ArtistListItem(
            artist = artist,
            onClick = { onArtistClick(artist) },
            onLongClick = { onArtistLongClick(artist) },
        )
    }
}
