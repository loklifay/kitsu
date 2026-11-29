package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.navigation.OnTabReselected
import dev.loklifay.kitsu.ui.screens.library.components.ALPHABET_RAIL_WIDTH
import dev.loklifay.kitsu.ui.screens.library.components.AlbumGridItem
import dev.loklifay.kitsu.ui.screens.library.components.AlbumListItem
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetIndex

@Composable
fun AlbumsTab(
    albums: List<Album>,
    onAlbumClick: (Album) -> Unit,
    onAlbumLongClick: (Album) -> Unit = {},
    gridView: Boolean = true,
    topPadding: Dp = 0.dp,
    /** Separate from [topPadding] so the rail follows the floating header without moving the list. */
    railTopPadding: Dp = topPadding,
    onAtTopChange: ((Boolean) -> Unit)? = null,
    alphabetBarMode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    onLetterChange: () -> Unit = {},
    indexLabel: ((Album) -> String)? = null,
    /** The list is already narrowed by a query, so an empty one means no match, not no library. */
    searchActive: Boolean = false,
) {
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    OnTabReselected("albums") {
        if (gridView) gridState.animateScrollToItem(0) else listState.animateScrollToItem(0)
    }
    LaunchedEffect(gridView, gridState, listState) {
        androidx.compose.runtime.snapshotFlow {
            if (gridView) {
                gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
            } else {
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            }
        }.collect { atTop -> onAtTopChange?.invoke(atTop) }
    }
    if (albums.isEmpty()) {
        if (searchActive) {
            NoResultsState(modifier = Modifier.padding(top = topPadding))
        } else {
            EmptyState(
                icon = lucide(Lucide.drawable.lucide_ic_disc_3),
                message = stringResource(R.string.empty_albums),
                modifier = Modifier.padding(top = topPadding),
            )
        }
    } else if (gridView) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 150.dp),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = if (indexLabel != null) ALPHABET_RAIL_WIDTH else 12.dp,
                    top = topPadding + 4.dp,
                    bottom = 4.dp + LocalBottomOverlayPadding.current,
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    items = albums,
                    key = { it.id },
                    contentType = { "album" },
                ) { album ->
                    AlbumGridItem(
                        album = album,
                        onClick = { onAlbumClick(album) },
                        onLongClick = { onAlbumLongClick(album) },
                    )
                }
            }
            AlphabetIndex(
                items = albums,
                gridState = gridState,
                label = indexLabel,
                mode = alphabetBarMode,
                onLetterChange = onLetterChange,
                topPadding = railTopPadding,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = topPadding + 4.dp,
                    bottom = 4.dp + LocalBottomOverlayPadding.current,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    items = albums,
                    key = { it.id },
                    contentType = { "album_row" },
                ) { album ->
                    AlbumListItem(
                        album = album,
                        onClick = { onAlbumClick(album) },
                        onLongClick = { onAlbumLongClick(album) },
                    )
                }
            }

            AlphabetIndex(
                items = albums,
                listState = listState,
                label = indexLabel,
                mode = alphabetBarMode,
                onLetterChange = onLetterChange,
                topPadding = railTopPadding,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}
