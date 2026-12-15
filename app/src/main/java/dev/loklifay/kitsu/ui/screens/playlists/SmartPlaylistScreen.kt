package dev.loklifay.kitsu.ui.screens.playlists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.shuffledCopy
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.library.components.COLLECTION_COVER_SIZE
import dev.loklifay.kitsu.ui.screens.library.components.CollectionHeader
import dev.loklifay.kitsu.ui.screens.library.components.TrackDetailScaffold
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.rememberDetailRows
import dev.loklifay.kitsu.ui.screens.library.components.rememberTrackScreenActions
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistCoverArt
import dev.loklifay.kitsu.ui.screens.playlists.components.SmartRulePills
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlaylistViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import dev.loklifay.kitsu.util.formatDuration
import kotlinx.coroutines.launch

@Composable
fun SmartPlaylistScreen(
    playlistId: Long,
    onNavigateBack: () -> Unit = {},
    onNavigateToEditor: (Long) -> Unit = {},
    navigation: TrackNavigation = TrackNavigation.NONE,
    onNavigateToPlaylist: (Long) -> Unit = {},
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
) {
    LaunchedEffect(playlistId) { playlistViewModel.loadPlaylist(playlistId) }

    val playlist by playlistViewModel.currentPlaylist.collectAsStateWithLifecycle()
    val order by remember(playlistId) { playlistViewModel.smartPlaylistOrder(playlistId) }.collectAsStateWithLifecycle()
    val pages = remember(playlistId) { playlistViewModel.smartPlaylistPages(playlistId) }.collectAsLazyPagingItems()
    val artwork by playlistViewModel.playlistArtwork.collectAsStateWithLifecycle()
    val trackCount = order?.size ?: 0
    val playbackSource = PlaybackSource.smartPlaylist(playlistId)
    val ruleGroup = playlist?.smartRules ?: SmartPlaylistRuleGroup()

    // Keyed on the id alone: the stored result rewrites the playlist's own counts, and a random rule would loop.
    LaunchedEffect(playlistId) { playlistViewModel.refreshSmartPlaylist(playlistId) }

    var menuPlaylist by remember { mutableStateOf<Playlist?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val playerState = playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentTrackId by remember { derivedStateOf { playerState.value.currentTrack?.id } }
    val currentIndex = remember(order, currentTrackId) { currentTrackId?.let { order?.rowOf(it) } ?: -1 }
    val jumpTarget by rememberUpdatedState(currentIndex to trackCount)
    val playFrom: (Int, Boolean) -> Unit = { index, shuffled ->
        order?.let {
            playerViewModel.playOrder(if (shuffled) it.ids.shuffledCopy() else it.ids, index, playbackSource)
        }
    }
    val goToPlaying: () -> Unit = {
        val (index, count) = jumpTarget
        if (index >= 0) scope.launch { listState.scrollToTrackRow(index, count) }
    }

    PlaylistEventToasts(playlistViewModel.events, onOpenPlaylist = onNavigateToPlaylist)

    val actions = rememberTrackScreenActions(
        onPlayNow = { track -> order?.rowOf(track.id)?.takeIf { it >= 0 }?.let { playFrom(it, false) } },
        navigation = navigation,
    )

    TrackDetailScaffold(
        title = playlist?.name ?: stringResource(R.string.playlist_smart_singular),
        rows = rememberDetailRows(order, pages),
        actions = actions,
        onNavigateBack = onNavigateBack,
        onTrackClick = { index -> playFrom(index, false) },
        listState = listState,
        loading = order == null,
        jumpToCurrent = true,
        selectionSource = playbackSource,
        topBarActions = {
            IconButton(onClick = { playlistViewModel.refreshSmartPlaylist(playlistId) }) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_refresh_cw),
                    contentDescription = stringResource(R.string.smart_refresh),
                )
            }
            IconButton(onClick = { menuPlaylist = playlist }, enabled = playlist != null) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                    contentDescription = stringResource(R.string.action_more),
                )
            }
        },
        emptyContent = {
            item(key = "empty") {
                EmptyState(
                    icon = lucide(Lucide.drawable.lucide_ic_sparkles),
                    message = stringResource(R.string.smart_no_matches),
                ) {
                    EmptyStateAction(
                        label = stringResource(R.string.smart_edit_rules),
                        onClick = { onNavigateToEditor(playlistId) },
                        icon = Lucide.drawable.lucide_ic_sliders_horizontal,
                    )
                }
            }
        },
    ) {
        item(key = "header") {
            SmartPlaylistHeader(
                playlist = playlist,
                trackCount = trackCount,
                totalDurationMs = order?.totalDurationMs ?: 0L,
                artworkUris = artwork[playlistId].orEmpty(),
                ruleGroup = ruleGroup,
                onEditRules = { onNavigateToEditor(playlistId) },
                onPlay = { playFrom(0, false) },
                onShuffle = { playFrom(0, true) },
                onGoToPlaying = goToPlaying,
            )
        }
    }

    PlaylistMenuHost(
        menuFor = menuPlaylist,
        onDismissMenu = { menuPlaylist = null },
        onAddTracks = {},
        onEditRules = onNavigateToEditor,
        onDelete = onNavigateBack,
        onGoToPlaying = goToPlaying.takeIf { currentIndex >= 0 },
        shownIds = order?.ids,
    )
}

@Composable
private fun SmartPlaylistHeader(
    playlist: Playlist?,
    trackCount: Int,
    totalDurationMs: Long,
    artworkUris: List<String>,
    ruleGroup: SmartPlaylistRuleGroup,
    onEditRules: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onGoToPlaying: () -> Unit,
) {
    CollectionHeader(
        title = playlist?.name.orEmpty(),
        facts = listOfNotNull(
            pluralStringResource(R.plurals.tracks_count, trackCount, trackCount),
            totalDurationMs.takeIf { it > 0 }?.formatDuration(),
        ),
        onPlay = onPlay,
        onShuffle = onShuffle,
        playEnabled = trackCount > 0,
        modifier = Modifier.doubleTapToPlaying(stringResource(R.string.playlist_go_to_playing), onGoToPlaying),
        artwork = {
            playlist?.let { current ->
                PlaylistCoverArt(
                    playlist = current,
                    size = COLLECTION_COVER_SIZE,
                    cornerRadius = KitsuRadius.L,
                    artworkUris = artworkUris,
                )
            }
        },
        extra = {
            Spacer(modifier = Modifier.height(12.dp))
            SmartRulePills(
                ruleGroup = ruleGroup,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(KitsuRadius.M))
                    .clickable(onClickLabel = stringResource(R.string.smart_edit_rules), onClick = onEditRules),
            )
        },
    )
}
