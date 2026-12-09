package dev.loklifay.kitsu.ui.screens.library.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.navigation.OnTabReselected

/**
 * How a library tab sits under the floating header: where its list starts, where the rail starts
 * (apart, so the rail can follow the header without the list moving), and how the rail behaves.
 */
class TabChrome(
    val topPadding: Dp,
    val railTopPadding: Dp,
    val onAtTopChange: ((Boolean) -> Unit)?,
    val alphabetBarMode: AlphabetBarMode,
    val onLetterChange: () -> Unit,
)

/** What an empty tab says: [icon] and [message] with no library, "no results" under a search. */
class TabEmptiness(@param:DrawableRes val icon: Int, @param:StringRes val message: Int, val searchActive: Boolean)

/**
 * The shell every indexed library tab shares: the list, the alphabet rail and the empty state. [railLabel] is null
 * when the list is not ordered by name; [empty] null means an empty list is always a search with no match.
 */
@Composable
fun <T> IndexedListTab(
    items: List<T>,
    key: (T) -> Any,
    contentType: String,
    railLabel: ((T) -> String)?,
    chrome: TabChrome,
    empty: TabEmptiness?,
    row: @Composable (T) -> Unit,
) {
    val listState = rememberLazyListState()
    OnTabReselected("albums") { listState.animateScrollToItem(0) }
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }.collect { atTop -> chrome.onAtTopChange?.invoke(atTop) }
    }
    val emptyState = empty?.takeUnless { it.searchActive }
    when {
        items.isNotEmpty() -> Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = chrome.topPadding, bottom = LocalBottomOverlayPadding.current),
            ) {
                items(items = items, key = key, contentType = { contentType }) { item -> row(item) }
            }
            AlphabetIndex(
                items = items,
                listState = listState,
                label = railLabel,
                mode = chrome.alphabetBarMode,
                onLetterChange = chrome.onLetterChange,
                topPadding = chrome.railTopPadding,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        emptyState != null -> EmptyState(
            icon = lucide(emptyState.icon),
            message = stringResource(emptyState.message),
            modifier = Modifier.padding(top = chrome.topPadding),
        )

        else -> NoResultsState(modifier = Modifier.padding(top = chrome.topPadding))
    }
}
