package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.stats.ListeningStatsCard
import dev.loklifay.kitsu.ui.screens.library.components.COLLECTION_COVER_SIZE
import dev.loklifay.kitsu.ui.screens.library.components.CollectionHeader
import dev.loklifay.kitsu.ui.screens.library.components.DetailRows
import dev.loklifay.kitsu.ui.screens.library.components.LibraryCollectionMenu
import dev.loklifay.kitsu.ui.screens.library.components.TrackDetailScaffold
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.rememberTrackScreenActions
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.AlbumDetailViewModel
import dev.loklifay.kitsu.ui.viewmodels.Loaded
import dev.loklifay.kitsu.ui.viewmodels.MenuSubject
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.valueOrNull
import dev.loklifay.kitsu.util.formatDuration

@Composable
@Suppress("LongMethod")
fun AlbumDetailScreen(
    onNavigateBack: () -> Unit = {},
    navigation: TrackNavigation = TrackNavigation.NONE,
    viewModel: AlbumDetailViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
) {
    val albumState by viewModel.album.collectAsStateWithLifecycle()
    val album = albumState.valueOrNull
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val dailyStats by viewModel.dailyStats.collectAsStateWithLifecycle()
    val tint by viewModel.artworkTint.collectAsStateWithLifecycle()
    val artistId by viewModel.artistId.collectAsStateWithLifecycle()
    val playbackSource = PlaybackSource.album(album?.id ?: 0L)
    var showMenu by remember { mutableStateOf(false) }
    val rows = remember(tracks) { DetailRows.Held(tracks) }

    val actions = rememberTrackScreenActions(
        onPlayNow = { track ->
            rows.rowOf(track.id).takeIf { it >= 0 }?.let { playerViewModel.playTracks(tracks, it, playbackSource) }
        },
        navigation = navigation,
    )

    TrackDetailScaffold(
        title = album?.name.orEmpty(),
        rows = rows,
        actions = actions,
        onNavigateBack = onNavigateBack,
        onTrackClick = { index -> playerViewModel.playTracks(tracks, index, playbackSource) },
        selectionSource = playbackSource,
        loading = albumState is Loaded.Loading,
        notFound = albumState is Loaded.Missing,
        showTrackNumber = true,
        groupByDisc = true,
        groupByWork = true,
        topBarActions = {
            if (album != null) {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                        contentDescription = stringResource(R.string.action_more),
                    )
                }
            }
        },
    ) {
        item(key = "header") {
            // The album artist is what holds a compilation together; the first track's is not.
            val credited = album?.let { it.albumArtist?.takeIf(String::isNotBlank) ?: it.artist }
            val totalDuration = tracks.sumOf { it.duration }
            CollectionHeader(
                title = album?.name.orEmpty(),
                subtitle = artistLabel(credited),
                onSubtitleClick = artistId?.let { id -> { navigation.toArtist(id) } },
                subtitleClickLabel = stringResource(R.string.action_go_to_artist),
                facts = listOfNotNull(
                    album?.year?.toString(),
                    pluralStringResource(R.plurals.tracks_count, tracks.size, tracks.size),
                    totalDuration.takeIf { it > 0 }?.formatDuration(),
                ),
                tint = tint,
                onPlay = { playerViewModel.playTracks(tracks, 0, playbackSource) },
                onShuffle = { playerViewModel.playTracks(tracks.shuffled(), 0, playbackSource) },
                playEnabled = tracks.isNotEmpty(),
                artwork = { AlbumCover(album?.artworkUri, album?.name) },
            )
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

    if (showMenu && album != null) {
        LibraryCollectionMenu(
            subject = MenuSubject.OfAlbum(album),
            onDismiss = { showMenu = false },
            onGoToArtist = navigation.toArtist,
        )
    }
}

@Composable
private fun AlbumCover(artworkUri: String?, name: String?) {
    Box(
        modifier = Modifier
            .size(COLLECTION_COVER_SIZE)
            .clip(RoundedCornerShape(KitsuRadius.L))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (artworkUri != null) {
            AsyncImage(
                model = artworkUri,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(200.dp),
            )
        } else {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_disc_3),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(80.dp),
            )
        }
    }
}
