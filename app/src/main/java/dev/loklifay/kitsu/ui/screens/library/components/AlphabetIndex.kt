package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.RailLetters
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pass `label = null` unless the list is sorted by that label. The label is folded as the sort key is, so «Élan»
 * files under E and «Ёлка» under Е. [leadingItems] counts items emitted before [items].
 */
@Composable
fun <T> AlphabetIndex(
    items: List<T>,
    listState: LazyListState,
    label: ((T) -> String)?,
    modifier: Modifier = Modifier,
    mode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    topPadding: Dp = 0.dp,
    leadingItems: Int = 0,
    onLetterChange: () -> Unit = {},
) {
    AlphabetIndex(
        letters = rememberRailLetters(items, label),
        listState = listState,
        modifier = modifier,
        mode = mode,
        topPadding = topPadding,
        leadingItems = leadingItems,
        onLetterChange = onLetterChange,
    )
}

/** The same rail over a grid of cells. */
@Composable
fun <T> AlphabetIndex(
    items: List<T>,
    gridState: LazyGridState,
    label: ((T) -> String)?,
    modifier: Modifier = Modifier,
    mode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    topPadding: Dp = 0.dp,
    onLetterChange: () -> Unit = {},
) {
    AlphabetIndex(
        letters = rememberRailLetters(items, label),
        gridState = gridState,
        modifier = modifier,
        mode = mode,
        topPadding = topPadding,
        onLetterChange = onLetterChange,
    )
}

/** A rail over a list that is not held in memory: the letters come with its order, read in SQL. */
@Composable
fun AlphabetIndex(
    letters: RailLetters?,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    mode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    topPadding: Dp = 0.dp,
    leadingItems: Int = 0,
    onLetterChange: () -> Unit = {},
) {
    AlphabetRail(
        letters = letters,
        firstVisibleIndex = { listState.firstVisibleItemIndex },
        scrollTo = { listState.animateScrollToItem(it) },
        modifier = modifier,
        mode = mode,
        topPadding = topPadding,
        leadingItems = leadingItems,
        onLetterChange = onLetterChange,
    )
}

@Composable
fun AlphabetIndex(
    letters: RailLetters?,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
    mode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    topPadding: Dp = 0.dp,
    onLetterChange: () -> Unit = {},
) {
    AlphabetRail(
        letters = letters,
        firstVisibleIndex = { gridState.firstVisibleItemIndex },
        scrollTo = { gridState.animateScrollToItem(it) },
        modifier = modifier,
        mode = mode,
        topPadding = topPadding,
        leadingItems = 0,
        onLetterChange = onLetterChange,
    )
}

/** Off the main thread: the pass folds every name. */
@Composable
private fun <T> rememberRailLetters(items: List<T>, label: ((T) -> String)?): RailLetters? {
    var letters by remember(items, label) { mutableStateOf<RailLetters?>(null) }
    LaunchedEffect(items, label) {
        letters = label?.let { name ->
            withContext(Dispatchers.Default) { RailLetters.of(items) { name(it).toSortKey() } }
        }
    }
    return letters
}

@Composable
private fun AlphabetRail(
    letters: RailLetters?,
    firstVisibleIndex: () -> Int,
    scrollTo: suspend (Int) -> Unit,
    mode: AlphabetBarMode,
    topPadding: Dp,
    leadingItems: Int,
    onLetterChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (letters == null || letters.available.isEmpty()) return

    val scope = rememberCoroutineScope()
    val currentScrollTo by rememberUpdatedState(scrollTo)
    val currentFirstVisible by rememberUpdatedState(firstVisibleIndex)
    // Held as State and read inside the bar, so scrolling the list repaints the rail alone.
    val listLetter = remember(letters, leadingItems) {
        derivedStateOf { letters.at(currentFirstVisible() - leadingItems) }
    }

    AlphabetScrollBar(
        availableLetters = letters.available,
        mode = mode,
        currentLetter = { listLetter.value },
        onLetterSelect = { letter ->
            val index = letters.firstRowOf(letter)
            if (index >= 0) scope.launch { currentScrollTo(index + leadingItems) }
        },
        onLetterChange = onLetterChange,
        modifier = modifier.padding(top = topPadding, bottom = LocalBottomOverlayPadding.current),
    )
}
