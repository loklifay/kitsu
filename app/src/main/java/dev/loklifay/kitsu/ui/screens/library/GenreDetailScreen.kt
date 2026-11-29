package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.library.components.CollectionHeader
import dev.loklifay.kitsu.ui.screens.library.components.GenreIcon
import dev.loklifay.kitsu.ui.screens.library.components.LibraryCollectionMenu
import dev.loklifay.kitsu.ui.screens.library.components.NameAvatar
import dev.loklifay.kitsu.ui.screens.library.components.TrackDetailScaffold
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.rememberDetailRows
import dev.loklifay.kitsu.ui.screens.library.components.rememberOrderTrackScreen
import dev.loklifay.kitsu.ui.viewmodels.GenreDetailViewModel
import dev.loklifay.kitsu.ui.viewmodels.Loaded
import dev.loklifay.kitsu.ui.viewmodels.MenuSubject
import dev.loklifay.kitsu.ui.viewmodels.valueOrNull
import dev.loklifay.kitsu.util.formatDuration

@Composable
fun GenreDetailScreen(
    onNavigateBack: () -> Unit = {},
    navigation: TrackNavigation = TrackNavigation.NONE,
    viewModel: GenreDetailViewModel = hiltViewModel(),
) {
    val genre = viewModel.genre
    val orderState by viewModel.order.collectAsStateWithLifecycle()
    val order = orderState.valueOrNull
    val pages = viewModel.pages.collectAsLazyPagingItems()
    val playbackSource = PlaybackSource.genre(genre)
    var showMenu by remember { mutableStateOf(false) }

    val screen = rememberOrderTrackScreen(order, playbackSource, navigation)
    val playback = screen.playback
    val actions = screen.actions

    TrackDetailScaffold(
        title = genre,
        rows = rememberDetailRows(order, pages),
        actions = actions,
        onNavigateBack = onNavigateBack,
        onTrackClick = playback::playRow,
        selectionSource = playbackSource,
        loading = orderState is Loaded.Loading,
        notFound = orderState is Loaded.Missing,
        topBarActions = {
            IconButton(onClick = { showMenu = true }) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                    contentDescription = stringResource(R.string.action_more),
                )
            }
        },
    ) {
        item(key = "header") {
            val count = order?.size ?: 0
            CollectionHeader(
                title = genre,
                facts = listOfNotNull(
                    pluralStringResource(R.plurals.tracks_count, count, count),
                    order?.totalDurationMs?.takeIf { it > 0 }?.formatDuration(),
                ),
                onPlay = playback::playAll,
                onShuffle = playback::shuffle,
                playEnabled = count > 0,
                artwork = { NameAvatar(name = genre, size = 120.dp, icon = GenreIcon.of(genre).drawable) },
            )
        }
    }

    if (showMenu) {
        LibraryCollectionMenu(subject = MenuSubject.OfGenre(genre), onDismiss = { showMenu = false })
    }
}
