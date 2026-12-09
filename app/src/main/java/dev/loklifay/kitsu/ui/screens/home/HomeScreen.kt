package dev.loklifay.kitsu.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.knownStats
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.CollectionContextMenu
import dev.loklifay.kitsu.ui.components.common.CollectionMenuIcon
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.TabHeader
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.listeningTimeLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.navigation.OnTabReselected
import dev.loklifay.kitsu.ui.screens.home.components.ActivityCalendar
import dev.loklifay.kitsu.ui.screens.home.components.RadioSection
import dev.loklifay.kitsu.ui.screens.home.components.WifiTransferCard
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.TrackScreenDialogs
import dev.loklifay.kitsu.ui.screens.library.components.rememberTrackScreenActions
import dev.loklifay.kitsu.ui.screens.onboarding.OnboardingPromptCard
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.CollectionAction
import dev.loklifay.kitsu.ui.viewmodels.HomeViewModel
import dev.loklifay.kitsu.ui.viewmodels.RadioViewModel
import dev.loklifay.kitsu.ui.viewmodels.UpcomingTrack
import dev.loklifay.kitsu.ui.viewmodels.rememberCollectionActions

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onOpenStatistics: () -> Unit = {},
    onOpenRadio: () -> Unit = {},
    onOpenSystemPlaylist: (String) -> Unit = {},
    onCustomize: () -> Unit = {},
    navigation: TrackNavigation = TrackNavigation.NONE,
    viewModel: HomeViewModel = hiltViewModel(),
    radioViewModel: RadioViewModel = hiltViewModel(),
) {
    val homePrefs by viewModel.homePreferences.collectAsStateWithLifecycle()
    val currentTrackId by viewModel.currentTrackId.collectAsStateWithLifecycle()
    val continuePlayback by viewModel.continuePlayback.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val mostPlayed by viewModel.mostPlayed.collectAsStateWithLifecycle()
    val recentlyAdded by viewModel.recentlyAdded.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val dailyMix by viewModel.dailyMix.collectAsStateWithLifecycle()
    val stats by viewModel.listeningStats.collectAsStateWithLifecycle()
    val randomTrack by viewModel.randomTrack.collectAsStateWithLifecycle()
    val queuePreview by viewModel.queuePreview.collectAsStateWithLifecycle()
    val activityCalendar by viewModel.activityCalendar.collectAsStateWithLifecycle()
    val onThisDay by viewModel.onThisDay.collectAsStateWithLifecycle()
    val stations by radioViewModel.stations.collectAsStateWithLifecycle()
    val onAir by radioViewModel.onAir.collectAsStateWithLifecycle()

    val collectionActions = rememberCollectionActions()
    var menuSection by remember { mutableStateOf<HomeSection?>(null) }

    // The row a track's menu was opened from, so "play" starts that row at the track.
    val menuRow = remember { mutableStateOf<TrackRow?>(null) }
    val onPlayNow: (Track) -> Unit = remember(viewModel) {
        { track ->
            val row = menuRow.value
            val index = row?.tracks?.indexOfFirst { it.id == track.id } ?: -1
            when {
                row == null || index < 0 -> viewModel.playTrack(track)
                row.play != null -> row.play.invoke(index)
                else -> viewModel.playTracks(row.tracks, index, row.source)
            }
        }
    }
    val trackActions = rememberTrackScreenActions(
        onPlayNow = onPlayNow,
        navigation = navigation,
    )
    val openTrackMenu: (TrackRow, Track) -> Unit = { row, track ->
        menuRow.value = row
        trackActions.openMenu(track)
    }

    fun rowOf(section: HomeSection): TrackRow? = when (section) {
        HomeSection.CONTINUE_PLAYBACK -> TrackRow(continuePlayback, PlaybackSource.Library)

        HomeSection.RECENTLY_PLAYED -> TrackRow(recentlyPlayed, section.source())

        HomeSection.MOST_PLAYED -> TrackRow(mostPlayed, section.source())

        HomeSection.RECENTLY_ADDED -> TrackRow(recentlyAdded, section.source())

        HomeSection.FAVORITES -> TrackRow(favorites, section.source())

        HomeSection.DAILY_MIX -> TrackRow(dailyMix, PlaybackSource.Library)

        HomeSection.ON_THIS_DAY -> TrackRow(onThisDay, PlaybackSource.Library)

        HomeSection.RANDOM_TRACK -> randomTrack?.let { TrackRow(listOf(it), PlaybackSource.Library) }

        HomeSection.QUEUE_PREVIEW -> TrackRow(
            tracks = queuePreview.map { it.track },
            source = PlaybackSource.Library,
            play = { index -> queuePreview.getOrNull(index)?.let { viewModel.skipToQueueItem(it.timelineIndex) } },
        )

        else -> null
    }

    val shown = orderedHomeSections(homePrefs.sectionsOrder).filter { it.isShown(homePrefs) }
    val wide = LocalWideLayout.current

    val gridState = rememberLazyStaggeredGridState()
    OnTabReselected("home") { gridState.animateScrollToItem(0) }

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(if (wide) 2 else 1),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current),
    ) {
        item(key = "greeting", span = StaggeredGridItemSpan.FullLine) {
            HomeGreeting(onCustomize = onCustomize)
        }
        item(key = "onboarding", span = StaggeredGridItemSpan.FullLine) {
            OnboardingPromptCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }

        if (shown.isEmpty()) {
            item(key = "empty", span = StaggeredGridItemSpan.FullLine) {
                EmptyState(
                    icon = lucide(Lucide.drawable.lucide_ic_layout_dashboard),
                    title = stringResource(R.string.home_empty_title),
                    message = stringResource(R.string.home_empty_message),
                ) {
                    EmptyStateAction(
                        label = stringResource(R.string.home_customize),
                        icon = Lucide.drawable.lucide_ic_sliders_horizontal,
                        onClick = onCustomize,
                    )
                }
            }
        }

        shown.forEach { section ->
            val row = rowOf(section)
            val header: @Composable () -> Unit = {
                SectionHeader(
                    title = stringResource(section.titleRes),
                    onMenu = { menuSection = section },
                    onSeeAll = when {
                        section.systemPlaylist != null -> {
                            { onOpenSystemPlaylist(section.systemPlaylist) }
                        }

                        section == HomeSection.RADIO -> onOpenRadio

                        else -> null
                    },
                ) {
                    if (row != null && section.playsAsList && row.tracks.isNotEmpty()) {
                        RowPlayButtons(
                            onPlay = { viewModel.playTracks(row.tracks, 0, row.source) },
                            onShuffle = { viewModel.playTracks(row.tracks.shuffled(), 0, row.source) },
                        )
                    }
                }
            }
            val hasContent = when (section) {
                HomeSection.CONTINUE_PLAYBACK -> continuePlayback.isNotEmpty()
                HomeSection.QUEUE_PREVIEW -> queuePreview.isNotEmpty()
                else -> !section.playsAsList || row?.tracks?.isNotEmpty() == true
            }
            if (hasContent) {
                item(key = section.id) {
                    Column(modifier = Modifier.padding(bottom = SECTION_GAP)) {
                        when (section) {
                            HomeSection.CONTINUE_PLAYBACK -> {
                                header()
                                val continueRow = TrackRow(continuePlayback, PlaybackSource.Library)
                                ContinuePlaybackRow(
                                    tracks = continuePlayback,
                                    onTrackClick = { viewModel.playTrack(it) },
                                    onTrackLongClick = { openTrackMenu(continueRow, it) },
                                )
                            }

                            HomeSection.RECENTLY_PLAYED, HomeSection.MOST_PLAYED, HomeSection.RECENTLY_ADDED,
                            HomeSection.FAVORITES, HomeSection.DAILY_MIX, HomeSection.ON_THIS_DAY,
                            -> {
                                val trackRow = row ?: return@Column
                                header()
                                TrackCarousel(
                                    tracks = trackRow.tracks,
                                    currentTrackId = currentTrackId,
                                    onTrackClick = { track ->
                                        val rowTracks = trackRow.tracks
                                        viewModel.playTracks(rowTracks, rowTracks.indexOf(track), trackRow.source)
                                    },
                                    onTrackLongClick = { openTrackMenu(trackRow, it) },
                                )
                            }

                            HomeSection.STATS -> {
                                header()
                                StatsCard(stats = stats, onClick = onOpenStatistics)
                            }

                            HomeSection.RANDOM_TRACK -> {
                                header()
                                RandomTrackCard(
                                    track = randomTrack,
                                    isPlaying = randomTrack?.id == currentTrackId,
                                    onPlay = { randomTrack?.let { viewModel.playTrack(it) } },
                                    onLongPress = { track ->
                                        openTrackMenu(TrackRow(listOf(track), PlaybackSource.Library), track)
                                    },
                                    onRefresh = { viewModel.refreshRandomTrack() },
                                )
                            }

                            HomeSection.QUEUE_PREVIEW -> {
                                header()
                                QueuePreviewCard(
                                    upcoming = queuePreview,
                                    onTrackClick = { viewModel.skipToQueueItem(it.timelineIndex) },
                                    onTrackLongClick = { entry -> row?.let { openTrackMenu(it, entry.track) } },
                                )
                            }

                            HomeSection.WIFI_TRANSFER -> WifiTransferCard(modifier = Modifier.padding(top = 12.dp))

                            HomeSection.RADIO -> {
                                header()
                                RadioSection(
                                    stations = stations,
                                    onAir = onAir,
                                    onOpenAll = onOpenRadio,
                                )
                            }

                            HomeSection.SHUFFLE_ALL -> ShuffleAllCard(onShuffle = { viewModel.shuffleAll() })

                            HomeSection.ACTIVITY_CALENDAR -> {
                                header()
                                HomeCard(onClick = null) {
                                    ActivityCalendar(dayActivity = activityCalendar, modifier = Modifier.padding(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    menuSection?.let { section ->
        val index = shown.indexOf(section)
        val hiddenMessage = stringResource(R.string.home_section_hidden, stringResource(section.titleRes))
        val undo = stringResource(R.string.action_undo)
        SectionMenu(
            section = section,
            row = rowOf(section)?.takeIf { section.playsAsList },
            canMoveUp = index > 0,
            canMoveDown = index in 0 until shown.lastIndex,
            onDismiss = { menuSection = null },
            onPlayRow = { action, row -> collectionActions.perform(action, row.source, row.tracks) },
            onMove = { step -> viewModel.moveSection(section, step) },
            onHide = {
                viewModel.hideSection(section)
                ToastManager.undoable(hiddenMessage, undo) { viewModel.showSection(section) }
            },
        )
    }

    TrackScreenDialogs(trackActions)
}

/** A Home row's tracks and where playing them leads back to; [play] overrides the default of playing the list. */
private class TrackRow(val tracks: List<Track>, val source: PlaybackSource, val play: ((index: Int) -> Unit)? = null)

/** Rows that stand for a list of their own, so ▶/🔀 and the collection menu make sense for them. */
private val HomeSection.playsAsList: Boolean
    get() = this in setOf(
        HomeSection.RECENTLY_PLAYED,
        HomeSection.MOST_PLAYED,
        HomeSection.RECENTLY_ADDED,
        HomeSection.FAVORITES,
        HomeSection.DAILY_MIX,
        HomeSection.ON_THIS_DAY,
    )

/** Home rows mirror the system playlists, so playback started here leads back to the right one. */
private fun HomeSection.source(): PlaybackSource =
    systemPlaylist?.let(PlaybackSource::systemPlaylist) ?: PlaybackSource.Library

@Composable
private fun HomeGreeting(onCustomize: () -> Unit) {
    TabHeader(title = stringResource(R.string.nav_home), icon = Lucide.drawable.lucide_ic_house) {
        IconButton(onClick = onCustomize) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_sliders_horizontal),
                contentDescription = stringResource(R.string.home_customize),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * A section's title. A tap goes to where the row comes from, when it has such a place; a long
 * press opens the section's own menu. [actions] sit before «Все».
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SectionHeader(
    title: String,
    onMenu: () -> Unit,
    onSeeAll: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val menuLabel = stringResource(R.string.home_section_actions)
    val seeAllLabel = stringResource(R.string.home_see_all)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 4.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(KitsuRadius.M))
                .combinedClickable(
                    onClick = onSeeAll ?: onMenu,
                    onClickLabel = if (onSeeAll != null) seeAllLabel else menuLabel,
                    onLongClick = onMenu,
                    onLongClickLabel = menuLabel,
                )
                .semantics { heading() }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
        actions()
        if (onSeeAll != null) {
            TextButton(onClick = onSeeAll) {
                Text(seeAllLabel)
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_chevron_right),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun RowPlayButtons(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier) {
        IconButton(onClick = onPlay) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_play),
                contentDescription = stringResource(R.string.action_play),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = onShuffle) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_shuffle),
                contentDescription = stringResource(R.string.action_shuffle),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * A section's menu: the four ways to play a row that is a list of its own, then where the section
 * sits on Home.
 */
@Composable
private fun SectionMenu(
    section: HomeSection,
    row: TrackRow?,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onPlayRow: (CollectionAction, TrackRow) -> Unit,
    onMove: (Int) -> Unit,
    onHide: () -> Unit,
) {
    val title = stringResource(section.titleRes)
    val placement: @Composable ColumnScope.() -> Unit = {
        ActionRow(
            icon = lucide(Lucide.drawable.lucide_ic_arrow_up),
            label = stringResource(R.string.home_section_up),
            enabled = canMoveUp,
            onClick = {
                onMove(-1)
                onDismiss()
            },
        )
        ActionRow(
            icon = lucide(Lucide.drawable.lucide_ic_arrow_down),
            label = stringResource(R.string.home_section_down),
            enabled = canMoveDown,
            onClick = {
                onMove(1)
                onDismiss()
            },
        )
        ActionRow(
            icon = lucide(Lucide.drawable.lucide_ic_eye_off),
            label = stringResource(R.string.action_hide),
            onClick = {
                onHide()
                onDismiss()
            },
        )
    }
    if (row != null && row.tracks.isNotEmpty()) {
        CollectionContextMenu(
            title = title,
            subtitle = pluralStringResource(R.plurals.tracks_count, row.tracks.size, row.tracks.size),
            onAction = { onPlayRow(it, row) },
            onDismiss = onDismiss,
            artwork = { CollectionMenuIcon(section.iconRes) },
            extraActions = placement,
        )
    } else {
        ActionSheet(
            onDismiss = onDismiss,
            header = { ActionSheetHeader(title = title, subtitle = null) { CollectionMenuIcon(section.iconRes) } },
        ) {
            ActionGroup(content = placement)
        }
    }
}

@Composable
private fun ContinuePlaybackRow(tracks: List<Track>, onTrackClick: (Track) -> Unit, onTrackLongClick: (Track) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(tracks, key = { it.id }) { track ->
            val progress = if (track.duration > 0) track.knownStats.savedPosition.toFloat() / track.duration else 0f
            HomeCard(
                onClick = { onTrackClick(track) },
                onLongClick = { onTrackLongClick(track) },
                modifier = Modifier.width(200.dp),
                shape = RoundedCornerShape(KitsuRadius.L),
                horizontalPadding = 0.dp,
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    HomeTrackLine(track = track, artSize = 48.dp)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackCarousel(
    tracks: List<Track>,
    currentTrackId: Long?,
    onTrackClick: (Track) -> Unit,
    onTrackLongClick: (Track) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(tracks.take(CAROUSEL_LIMIT), key = { it.id }) { track ->
            TrackCarouselItem(
                track = track,
                isPlaying = track.id == currentTrackId,
                onClick = { onTrackClick(track) },
                onLongClick = { onTrackLongClick(track) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackCarouselItem(track: Track, isPlaying: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val coverShape = RoundedCornerShape(KitsuRadius.S)
    Column(
        modifier = Modifier
            .width(CAROUSEL_ITEM_WIDTH)
            .clip(RoundedCornerShape(KitsuRadius.M))
            .combinedClickable(
                onClick = onClick,
                onClickLabel = stringResource(R.string.action_play),
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(R.string.home_track_actions),
            )
            // Keeps the last line clear of the rounded corners the ripple is clipped to.
            .padding(top = 4.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(CAROUSEL_COVER)
                .clip(coverShape)
                .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (track.artworkUri != null) {
                AsyncImage(
                    model = track.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_music),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (isPlaying) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scheme.primary.copy(alpha = PLAYING_SCRIM_ALPHA)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_audio_lines),
                        contentDescription = null,
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isPlaying) scheme.primary else scheme.onSurface,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            text = artistLabel(track.artist),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun StatsCard(stats: HomeViewModel.ListeningStats, onClick: () -> Unit) {
    HomeCard(onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            StatItem(
                value = listeningTimeLabel(stats.totalListeningTimeMs),
                label = stringResource(R.string.home_stats_weekly_time),
            )
            StatItem(
                value = stats.tracksPlayedToday.toString(),
                label = stringResource(R.string.home_stats_today_tracks),
            )
            StatItem(
                value = stats.totalTracks.toString(),
                label = stringResource(R.string.home_stats_total_tracks),
            )
        }
    }
}

@Composable
private fun StatItem(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RandomTrackCard(
    track: Track?,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onLongPress: (Track) -> Unit,
    onRefresh: () -> Unit,
) {
    HomeCard(onClick = onPlay, onLongClick = track?.let { { onLongPress(it) } }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onRefresh) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_dices),
                    contentDescription = stringResource(R.string.home_random_refresh),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            if (track != null) {
                HomeTrackLine(
                    track = track,
                    artSize = 48.dp,
                    titleWeight = FontWeight.SemiBold,
                    titleColor = if (isPlaying) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onPlay) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_play),
                        contentDescription = stringResource(R.string.action_play),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.home_random_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** What plays next; a tap jumps there inside the queue that is already playing. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueuePreviewCard(
    upcoming: List<UpcomingTrack>,
    onTrackClick: (UpcomingTrack) -> Unit,
    onTrackLongClick: (UpcomingTrack) -> Unit,
) {
    HomeCard(onClick = null) {
        Column(modifier = Modifier.padding(8.dp)) {
            upcoming.forEach { entry ->
                HomeTrackLine(
                    track = entry.track,
                    artSize = 40.dp,
                    titleStyle = MaterialTheme.typography.bodyMedium,
                    subtitleStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(KitsuRadius.M))
                        .combinedClickable(
                            onClick = { onTrackClick(entry) },
                            onClickLabel = stringResource(R.string.action_play),
                            onLongClick = { onTrackLongClick(entry) },
                            onLongClickLabel = stringResource(R.string.home_track_actions),
                        )
                        .padding(8.dp),
                )
            }
        }
    }
}

@Composable
private fun ShuffleAllCard(onShuffle: () -> Unit) {
    HomeCard(onClick = onShuffle, modifier = Modifier.padding(top = 12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_shuffle),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = stringResource(R.string.home_shuffle_all),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** The container every Home card shares. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeCard(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(KitsuRadius.XXL),
    horizontalPadding: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier
                },
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        content = content,
    )
}

/** Cover, title and artist on one line, as the Home cards draw a track. */
@Composable
private fun HomeTrackLine(
    track: Track,
    artSize: Dp,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodySmall,
    titleWeight: FontWeight? = null,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(artSize)
                .clip(RoundedCornerShape(if (artSize > 40.dp) 10.dp else 8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (track.artworkUri != null) {
                AsyncImage(
                    model = track.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_music),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(artSize / 2),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = titleStyle,
                fontWeight = titleWeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = titleColor,
            )
            Text(
                text = artistLabel(track.artist),
                style = subtitleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val CAROUSEL_LIMIT = 15
private val CAROUSEL_COVER = 44.dp
private val CAROUSEL_ITEM_WIDTH = 100.dp
private const val PLAYING_SCRIM_ALPHA = 0.45f
private val SECTION_GAP = 8.dp
