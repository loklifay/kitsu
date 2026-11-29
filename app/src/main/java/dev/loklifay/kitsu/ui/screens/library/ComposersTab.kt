package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.IndexedListTab
import dev.loklifay.kitsu.ui.screens.library.components.NamedCountListItem
import dev.loklifay.kitsu.ui.screens.library.components.TabChrome

/** Shown only while some track names a composer, so an empty list here can only be a search with no match. */
@Composable
fun ComposersTab(
    composers: List<ComposerWithCount>,
    onComposerClick: (String) -> Unit,
    onComposerMenu: (ComposerWithCount) -> Unit,
    topPadding: Dp = 0.dp,
    railTopPadding: Dp = topPadding,
    onAtTopChange: ((Boolean) -> Unit)? = null,
    alphabetBarMode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    onLetterChange: () -> Unit = {},
    sortedByName: Boolean = true,
) {
    IndexedListTab(
        items = composers,
        key = { it.name },
        contentType = "composer",
        railLabel = { composer: ComposerWithCount -> composer.sortName ?: composer.name }.takeIf { sortedByName },
        chrome = TabChrome(topPadding, railTopPadding, onAtTopChange, alphabetBarMode, onLetterChange),
        empty = null,
    ) { composer ->
        NamedCountListItem(
            name = composer.name,
            trackCount = composer.trackCount,
            onClick = { onComposerClick(composer.name) },
            onMoreClick = { onComposerMenu(composer) },
        )
    }
}
