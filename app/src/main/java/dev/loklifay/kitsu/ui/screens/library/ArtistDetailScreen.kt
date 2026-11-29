package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.stats.ListeningStatsCard
import dev.loklifay.kitsu.ui.screens.library.components.AlbumGridItem
import dev.loklifay.kitsu.ui.screens.library.components.CollectionHeader
import dev.loklifay.kitsu.ui.screens.library.components.LibraryCollectionMenu
import dev.loklifay.kitsu.ui.screens.library.components.NameAvatar
import dev.loklifay.kitsu.ui.screens.library.components.TrackDetailScaffold
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.rememberDetailRows
import dev.loklifay.kitsu.ui.screens.library.components.rememberOrderTrackScreen
import dev.loklifay.kitsu.ui.viewmodels.ArtistDetailViewModel
import dev.loklifay.kitsu.ui.viewmodels.Loaded
import dev.loklifay.kitsu.ui.viewmodels.MenuSubject
import dev.loklifay.kitsu.ui.viewmodels.PhotoLookup
import dev.loklifay.kitsu.ui.viewmodels.valueOrNull

@Composable
@Suppress("LongMethod")
fun ArtistDetailScreen(
    onNavigateBack: () -> Unit = {},
    navigation: TrackNavigation = TrackNavigation.NONE,
    viewModel: ArtistDetailViewModel = hiltViewModel(),
) {
    val artistState by viewModel.artist.collectAsStateWithLifecycle()
    val artist = artistState.valueOrNull
    val order by viewModel.order.collectAsStateWithLifecycle()
    val pages = viewModel.pages.collectAsLazyPagingItems()
    val trackCount = order?.size ?: 0
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val dailyStats by viewModel.dailyStats.collectAsStateWithLifecycle()
    val photoLookup by viewModel.photoLookup.collectAsStateWithLifecycle()
    val playbackSource = PlaybackSource.artist(artist?.id ?: 0L)
    var menuSubject by remember { mutableStateOf<MenuSubject?>(null) }
    PhotoLookupToast(photoLookup, onShow = viewModel::clearPhotoLookup)

    val screen = rememberOrderTrackScreen(order, playbackSource, navigation)
    val playback = screen.playback
    val actions = screen.actions

    TrackDetailScaffold(
        title = artistLabel(artist?.name),
        rows = rememberDetailRows(order, pages),
        actions = actions,
        onNavigateBack = onNavigateBack,
        onTrackClick = playback::playRow,
        selectionSource = playbackSource,
        loading = artistState is Loaded.Loading,
        notFound = artistState is Loaded.Missing,
        topBarActions = {
            if (artist != null) {
                IconButton(onClick = { menuSubject = MenuSubject.OfArtist(artist) }) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                        contentDescription = stringResource(R.string.action_more),
                    )
                }
            }
        },
        tracksHeader = {
            item(key = "tracks_title") { SectionTitle(stringResource(R.string.tab_tracks)) }
        },
    ) {
        item(key = "header") {
            CollectionHeader(
                title = artistLabel(artist?.name),
                facts = listOf(
                    pluralStringResource(R.plurals.tracks_count, trackCount, trackCount),
                    pluralStringResource(R.plurals.albums_count, albums.size, albums.size),
                ),
                onPlay = playback::playAll,
                onShuffle = playback::shuffle,
                playEnabled = trackCount > 0,
                artwork = {
                    if (artist?.artworkUri != null) {
                        AsyncImage(
                            model = artist.artworkUri,
                            contentDescription = artist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(PHOTO_SIZE).clip(CircleShape),
                        )
                    } else {
                        NameAvatar(name = artistLabel(artist?.name), size = PHOTO_SIZE)
                    }
                },
            ) {
                if (artist != null && artist.artworkUri == null) {
                    FindPhotoButton(searching = photoLookup == PhotoLookup.SEARCHING, onClick = viewModel::findPhoto)
                }
            }
        }

        if (albums.isNotEmpty()) {
            item(key = "albums_title") { SectionTitle(stringResource(R.string.tab_albums)) }
            item(key = "albums_row") {
                AlbumsRow(
                    albums = albums,
                    onOpen = { navigation.toAlbum(it.id) },
                    onMenu = { menuSubject = MenuSubject.OfAlbum(it) },
                )
            }
        }

        if (dailyStats.totalPlayCount > 0) {
            item(key = "stats") {
                ListeningStatsCard(
                    dailyPlayCounts = dailyStats.playCounts,
                    totalPlayCount = dailyStats.totalPlayCount,
                    totalListeningMs = dailyStats.totalListeningMs,
                    dayLabels = dailyStats.dayLabels,
                )
            }
        }
    }

    menuSubject?.let { subject ->
        LibraryCollectionMenu(
            subject = subject,
            onDismiss = { menuSubject = null },
            onGoToArtist = navigation.toArtist,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun AlbumsRow(albums: List<Album>, onOpen: (Album) -> Unit, onMenu: (Album) -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            AlbumGridItem(
                album = album,
                onClick = { onOpen(album) },
                onLongClick = { onMenu(album) },
                modifier = Modifier.width(140.dp),
            )
        }
    }
}

@Composable
private fun FindPhotoButton(searching: Boolean, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = !searching, modifier = Modifier.padding(top = 12.dp)) {
        if (searching) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                lucide(Lucide.drawable.lucide_ic_image_down),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(stringResource(R.string.artist_find_photo), modifier = Modifier.padding(start = 8.dp))
    }
}

/** Says how the lookup ended; a found photo speaks for itself. */
@Composable
private fun PhotoLookupToast(lookup: PhotoLookup?, onShow: () -> Unit) {
    val resources = LocalResources.current
    val currentOnShow by rememberUpdatedState(onShow)
    LaunchedEffect(lookup) {
        val message = when (lookup) {
            PhotoLookup.NOT_FOUND -> R.string.artist_photo_not_found
            PhotoLookup.NO_SOURCE -> R.string.artist_photo_no_source
            else -> null
        }
        if (message != null) ToastManager.show(resources.getString(message), ToastType.INFO)
        if (lookup != null && lookup != PhotoLookup.SEARCHING) currentOnShow()
    }
}

private val PHOTO_SIZE = 140.dp
