package dev.loklifay.kitsu.ui.screens.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PlaylistPreferences
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.shuffledCopy
import dev.loklifay.kitsu.domain.service.StatsPeriod
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.components.stats.statsPeriodLabel
import dev.loklifay.kitsu.ui.screens.library.components.COLLECTION_COVER_SIZE
import dev.loklifay.kitsu.ui.screens.library.components.CollectionHeader
import dev.loklifay.kitsu.ui.screens.library.components.DetailRows
import dev.loklifay.kitsu.ui.screens.library.components.TrackDetailScaffold
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.rememberTrackScreenActions
import dev.loklifay.kitsu.ui.screens.playlists.components.NamePromptDialog
import dev.loklifay.kitsu.ui.screens.playlists.components.SystemPlaylistKind
import dev.loklifay.kitsu.ui.screens.playlists.components.iconTint
import dev.loklifay.kitsu.ui.screens.settings.PlaylistLimitSlider
import dev.loklifay.kitsu.ui.screens.settings.components.SegmentedSettingsTile
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlaylistViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import kotlinx.coroutines.launch

@Composable
fun SystemPlaylistScreen(
    systemType: String,
    onNavigateBack: () -> Unit = {},
    navigation: TrackNavigation = TrackNavigation.NONE,
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
) {
    val kind = SystemPlaylistKind.fromKey(systemType) ?: SystemPlaylistKind.FAVORITES
    val content by remember(systemType) { playlistViewModel.systemPlaylist(systemType) }.collectAsStateWithLifecycle()
    val pages = remember(systemType) { playlistViewModel.systemPlaylistPages(systemType) }.collectAsLazyPagingItems()
    val rows = remember(content, pages) {
        content?.order?.let { DetailRows.Paged(it, pages) } ?: DetailRows.Held(content?.tracks.orEmpty())
    }
    val plays = content?.plays
    val prefs by playlistViewModel.playlistPreferences.collectAsStateWithLifecycle()
    val topPeriod by playlistViewModel.topPeriod.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val playbackSource = PlaybackSource.systemPlaylist(systemType)
    val title = stringResource(kind.title)

    var showSaveAsPlaylist by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val playerState = playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentTrackId by remember { derivedStateOf { playerState.value.currentTrack?.id } }
    val currentIndex = remember(rows, currentTrackId) { currentTrackId?.let(rows::rowOf) ?: -1 }
    val jumpTarget by rememberUpdatedState(currentIndex to rows.size)
    val goToPlaying: () -> Unit = {
        val (index, count) = jumpTarget
        if (index >= 0) scope.launch { listState.scrollToTrackRow(index, count) }
    }

    val playFrom: (Int, Boolean) -> Unit = { index, shuffled ->
        when (rows) {
            is DetailRows.Held -> {
                val tracks = if (shuffled) rows.tracks.shuffled() else rows.tracks
                playerViewModel.playTracks(tracks, index, playbackSource)
            }

            is DetailRows.Paged -> {
                val ids = if (shuffled) rows.order.ids.shuffledCopy() else rows.order.ids
                playerViewModel.playOrder(ids, index, playbackSource)
            }
        }
    }

    val actions = rememberTrackScreenActions(
        onPlayNow = { track -> rows.rowOf(track.id).takeIf { it >= 0 }?.let { playFrom(it, false) } },
        navigation = navigation,
    )

    TrackDetailScaffold(
        title = title,
        rows = rows,
        actions = actions,
        onNavigateBack = onNavigateBack,
        onTrackClick = { index -> playFrom(index, false) },
        listState = listState,
        loading = content == null,
        jumpToCurrent = true,
        selectionSource = playbackSource,
        trackTrailing = plays?.let { counts -> { track -> PlayCountBadge(counts[track.id] ?: 0) } },
        backdrop = kind.iconTint.copy(alpha = GRADIENT_ALPHA),
        topBarActions = {
            if (rows.size > 0) {
                IconButton(onClick = { showSaveAsPlaylist = true }) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_list_plus),
                        contentDescription = stringResource(R.string.queue_save_as_playlist),
                    )
                }
            }
        },
        emptyContent = {
            item(key = "empty") {
                EmptyState(icon = lucide(kind.icon), message = stringResource(kind.emptyMessage))
            }
        },
    ) {
        item(key = "header") {
            SystemPlaylistHeader(
                title = title,
                kind = kind,
                trackCount = rows.size,
                scope = scopeLabel(kind, prefs, topPeriod),
                onChangeScope = { showSettings = true },
                onPlayAll = { playFrom(0, false) },
                onShuffle = { playFrom(0, true) },
                onGoToPlaying = goToPlaying,
            )
        }
    }

    if (showSettings) {
        SystemPlaylistScopeSheet(
            kind = kind,
            prefs = prefs,
            topPeriod = topPeriod,
            onRecentlyPlayedLimit = playlistViewModel::setRecentlyPlayedLimit,
            onMostPlayedLimit = playlistViewModel::setMostPlayedLimit,
            onRecentlyAddedPeriod = playlistViewModel::setRecentlyAddedPeriod,
            onTopPeriod = playlistViewModel::setTopPeriod,
            onDismiss = { showSettings = false },
        )
    }

    if (showSaveAsPlaylist) {
        NamePromptDialog(
            title = stringResource(R.string.queue_save_dialog_title),
            confirmText = stringResource(R.string.action_create),
            initialValue = title,
            onDismiss = { showSaveAsPlaylist = false },
            onConfirm = { name ->
                showSaveAsPlaylist = false
                playlistViewModel.createPlaylistWithTracks(name, rows.idsInOrder())
                context.showToast(R.string.added_to_playlist, ToastType.SUCCESS)
            },
        )
    }
}

/** What the playlist is cut to ("the last 100", "this month"), or null for favourites, which take everything. */
@Composable
private fun scopeLabel(kind: SystemPlaylistKind, prefs: PlaylistPreferences, topPeriod: StatsPeriod): String? =
    when (kind) {
        SystemPlaylistKind.FAVORITES -> null

        SystemPlaylistKind.RECENTLY_PLAYED -> limitLabel(prefs.recentlyPlayedLimit, R.string.system_playlist_scope_last)

        SystemPlaylistKind.MOST_PLAYED -> limitLabel(prefs.mostPlayedLimit, R.string.system_playlist_scope_top)

        SystemPlaylistKind.RECENTLY_ADDED -> stringResource(
            when (prefs.recentlyAddedPeriod) {
                "off" -> R.string.playlist_disabled
                "week" -> R.string.period_week
                "month" -> R.string.period_month
                else -> R.string.period_all_time
            },
        )

        SystemPlaylistKind.TOP_OF_PERIOD -> statsPeriodLabel(topPeriod)
    }

@Composable
private fun limitLabel(limit: Int, format: Int): String =
    if (limit <= 0) stringResource(R.string.playlist_disabled) else stringResource(format, limit)

@Composable
private fun SystemPlaylistHeader(
    title: String,
    kind: SystemPlaylistKind,
    trackCount: Int,
    scope: String?,
    onChangeScope: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onGoToPlaying: () -> Unit,
) {
    val tint = kind.iconTint
    CollectionHeader(
        title = title,
        facts = listOf(pluralStringResource(R.plurals.tracks_count, trackCount, trackCount)),
        onPlay = onPlayAll,
        onShuffle = onShuffle,
        playEnabled = trackCount > 0,
        modifier = Modifier.doubleTapToPlaying(stringResource(R.string.playlist_go_to_playing), onGoToPlaying),
        artwork = {
            Box(
                modifier = Modifier
                    .size(COLLECTION_COVER_SIZE)
                    .clip(RoundedCornerShape(KitsuRadius.L))
                    .background(tint.copy(alpha = ICON_BACKGROUND_ALPHA)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    lucide(kind.icon),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(SYSTEM_ICON_SIZE),
                )
            }
        },
        extra = {
            if (scope != null) {
                Spacer(modifier = Modifier.height(8.dp))
                ScopePill(text = scope, onClick = onChangeScope)
            }
        },
    )
}

/** The playlist's cut with a pencil: a tap opens what it can be changed to. */
@Composable
private fun ScopePill(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.action_change), onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_pencil),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun PlayCountBadge(plays: Int) {
    Text(
        text = pluralStringResource(R.plurals.stats_play_count, plays, plays),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(end = 8.dp),
    )
}

/** The same controls as Settings → Library → System playlists, for the one playlist on screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SystemPlaylistScopeSheet(
    kind: SystemPlaylistKind,
    prefs: PlaylistPreferences,
    topPeriod: StatsPeriod,
    onRecentlyPlayedLimit: (Int) -> Unit,
    onMostPlayedLimit: (Int) -> Unit,
    onRecentlyAddedPeriod: (String) -> Unit,
    onTopPeriod: (StatsPeriod) -> Unit,
    onDismiss: () -> Unit,
) {
    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetTitle(stringResource(kind.title))
            when (kind) {
                SystemPlaylistKind.FAVORITES -> Unit

                SystemPlaylistKind.RECENTLY_PLAYED -> PlaylistLimitSlider(
                    title = stringResource(R.string.library_recently_played_limit),
                    currentValue = prefs.recentlyPlayedLimit,
                    onValueChange = onRecentlyPlayedLimit,
                    icon = lucide(kind.icon),
                )

                SystemPlaylistKind.MOST_PLAYED -> PlaylistLimitSlider(
                    title = stringResource(R.string.library_most_played_limit),
                    currentValue = prefs.mostPlayedLimit,
                    onValueChange = onMostPlayedLimit,
                    icon = lucide(kind.icon),
                )

                SystemPlaylistKind.RECENTLY_ADDED -> SegmentedSettingsTile(
                    title = stringResource(R.string.library_recently_added_period),
                    icon = lucide(kind.icon),
                    selectedKey = prefs.recentlyAddedPeriod,
                    options = listOf(
                        "off" to stringResource(R.string.playlist_disabled),
                        "week" to stringResource(R.string.period_week),
                        "month" to stringResource(R.string.period_month),
                        "all" to stringResource(R.string.period_all_time),
                    ),
                    onSelect = onRecentlyAddedPeriod,
                )

                SystemPlaylistKind.TOP_OF_PERIOD -> SlidingSegmentedControl(
                    options = TOP_PERIODS.map { statsPeriodLabel(it) },
                    selectedIndex = TOP_PERIODS.indexOf(topPeriod).coerceAtLeast(0),
                    onSelect = { onTopPeriod(TOP_PERIODS[it]) },
                )
            }
        }
    }
}

private val TOP_PERIODS = listOf(StatsPeriod.WEEK, StatsPeriod.MONTH, StatsPeriod.YEAR, StatsPeriod.ALL_TIME)
private const val GRADIENT_ALPHA = 0.4f
private const val ICON_BACKGROUND_ALPHA = 0.22f

private val SYSTEM_ICON_SIZE = 72.dp
