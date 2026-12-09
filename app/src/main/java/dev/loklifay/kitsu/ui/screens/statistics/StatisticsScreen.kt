package dev.loklifay.kitsu.ui.screens.statistics

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.service.ListeningTimeline
import dev.loklifay.kitsu.domain.service.PeriodSummary
import dev.loklifay.kitsu.domain.service.StatsMetric
import dev.loklifay.kitsu.domain.service.StatsPeriod
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.CollectionContextMenu
import dev.loklifay.kitsu.ui.components.common.CollectionMenuIcon
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.listeningTimeLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.components.stats.ListeningBarChart
import dev.loklifay.kitsu.ui.components.stats.bucketLabel
import dev.loklifay.kitsu.ui.components.stats.labelledBars
import dev.loklifay.kitsu.ui.components.stats.percentChange
import dev.loklifay.kitsu.ui.components.stats.statsPeriodLabel
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.StatisticsViewModel
import dev.loklifay.kitsu.ui.viewmodels.StatsTop
import dev.loklifay.kitsu.ui.viewmodels.rememberCollectionActions
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import java.time.ZoneId

/** A top row's long press: the album or artist whose collection menu is open. */
private sealed interface StatsMenu {
    data class Album(val id: Long, val title: String, val subtitle: String, val artworkUri: String?) : StatsMenu
    data class Artist(val id: Long, val name: String, val artworkUri: String?) : StatsMenu
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    onNavigateBack: () -> Unit = {},
    onNavigateToArtist: (Long) -> Unit = {},
    onNavigateToAlbum: (Long) -> Unit = {},
    viewModel: StatisticsViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
) {
    val selectedPeriod by viewModel.selectedPeriod.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val timeline by viewModel.timeline.collectAsStateWithLifecycle()
    val metric by viewModel.metric.collectAsStateWithLifecycle()
    val expanded by viewModel.expanded.collectAsStateWithLifecycle()
    val topTracks by viewModel.topTracks.collectAsStateWithLifecycle()
    val topArtists by viewModel.topArtists.collectAsStateWithLifecycle()
    val topAlbums by viewModel.topAlbums.collectAsStateWithLifecycle()
    val totalTrackCount by viewModel.totalTrackCount.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val collectionActions = rememberCollectionActions()
    var showExport by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<StatsMenu?>(null) }

    val onExported = { context.showToast(R.string.stats_export_success, ToastType.SUCCESS) }
    val onExportFailed = { context.showToast(R.string.stats_export_error, ToastType.ERROR) }
    val jsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let { viewModel.exportJson(it, onExported, onExportFailed) } }
    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> uri?.let { viewModel.exportCsv(it, onExported, onExportFailed) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stats_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showExport = true }) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_file_down),
                            contentDescription = stringResource(R.string.stats_export),
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        val byTime = metric == StatsMetric.LISTENING_TIME
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 16.dp + LocalBottomOverlayPadding.current,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "periods") {
                SlidingSegmentedControl(
                    options = StatsPeriod.entries.map { statsPeriodLabel(it) },
                    selectedIndex = selectedPeriod.ordinal,
                    onSelect = { viewModel.selectPeriod(StatsPeriod.entries[it]) },
                )
            }

            item(key = "totals") {
                SummaryTiles(summary = summary, libraryTracks = totalTrackCount)
            }

            timeline?.takeIf { line -> line.buckets.any { it.plays > 0 } }?.let { line ->
                item(key = "timeline") { TimelineCard(line) }
            }

            val nothing = topTracks.isEmpty() && topArtists.isEmpty() && topAlbums.isEmpty()
            if (nothing) {
                item(key = "empty") {
                    EmptyState(
                        icon = lucide(Lucide.drawable.lucide_ic_headphones),
                        message = stringResource(R.string.stats_no_data),
                    )
                }
            } else {
                item(key = "metric") {
                    SlidingSegmentedControl(
                        options = listOf(
                            stringResource(R.string.stats_metric_time),
                            stringResource(R.string.stats_metric_plays),
                        ),
                        selectedIndex = if (byTime) 0 else 1,
                        onSelect = {
                            viewModel.selectMetric(if (it == 0) StatsMetric.LISTENING_TIME else StatsMetric.PLAYS)
                        },
                        icons = listOf(
                            lucide(Lucide.drawable.lucide_ic_clock),
                            lucide(Lucide.drawable.lucide_ic_hash),
                        ),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            topSection(
                key = "tracks",
                title = R.string.stats_top_tracks,
                rows = topTracks,
                expanded = StatsTop.TRACKS in expanded,
                onToggle = { viewModel.toggleExpanded(StatsTop.TRACKS) },
                weight = { if (byTime) it.listenedMs.toFloat() else it.playCount.toFloat() },
                rowKey = { "track_${it.track.id}" },
            ) { index, entry, share ->
                RankedRow(
                    rank = index + 1,
                    title = entry.track.title,
                    subtitle = artistLabel(entry.track.artist),
                    value = valueLabel(byTime, entry.listenedMs, entry.playCount),
                    share = share,
                    onClick = {
                        playerViewModel.playTracks(topTracks.map { it.track }, index, PlaybackSource.Library)
                    },
                ) { Cover(entry.track.artworkUri, Lucide.drawable.lucide_ic_music) }
            }

            topSection(
                key = "artists",
                title = R.string.stats_top_artists,
                rows = topArtists,
                expanded = StatsTop.ARTISTS in expanded,
                onToggle = { viewModel.toggleExpanded(StatsTop.ARTISTS) },
                weight = { if (byTime) it.totalDurationMs.toFloat() else it.playCount.toFloat() },
                rowKey = { "artist_${it.artistId}_${it.artist}" },
            ) { index, artist, share ->
                val name = artistLabel(artist.artist)
                RankedRow(
                    rank = index + 1,
                    title = name,
                    subtitle = valueLabel(!byTime, artist.totalDurationMs, artist.playCount),
                    value = valueLabel(byTime, artist.totalDurationMs, artist.playCount),
                    share = share,
                    onClick = { if (artist.artistId > 0) onNavigateToArtist(artist.artistId) },
                    onLongClick = if (artist.artistId > 0) {
                        { menu = StatsMenu.Artist(artist.artistId, name, artist.artworkUri) }
                    } else {
                        null
                    },
                ) { Cover(artist.artworkUri, Lucide.drawable.lucide_ic_user) }
            }

            topSection(
                key = "albums",
                title = R.string.stats_top_albums,
                rows = topAlbums,
                expanded = StatsTop.ALBUMS in expanded,
                onToggle = { viewModel.toggleExpanded(StatsTop.ALBUMS) },
                weight = { if (byTime) it.totalDurationMs.toFloat() else it.playCount.toFloat() },
                rowKey = { "album_${it.albumId}" },
            ) { index, album, share ->
                val artist = artistLabel(album.artist)
                RankedRow(
                    rank = index + 1,
                    title = album.album,
                    subtitle = artist,
                    value = valueLabel(byTime, album.totalDurationMs, album.playCount),
                    share = share,
                    onClick = { onNavigateToAlbum(album.albumId) },
                    onLongClick = { menu = StatsMenu.Album(album.albumId, album.album, artist, album.artworkUri) },
                ) { Cover(album.artworkUri, Lucide.drawable.lucide_ic_disc_3) }
            }
        }
    }

    when (val open = menu) {
        is StatsMenu.Album -> CollectionContextMenu(
            title = open.title,
            subtitle = open.subtitle,
            onAction = { action ->
                collectionActions.perform(action, PlaybackSource.album(open.id)) { viewModel.albumTracks(open.id) }
            },
            onDismiss = { menu = null },
            artwork = { MenuArtwork(open.artworkUri, Lucide.drawable.lucide_ic_disc_3) },
        )

        is StatsMenu.Artist -> CollectionContextMenu(
            title = open.name,
            subtitle = null,
            onAction = { action ->
                collectionActions.perform(action, PlaybackSource.artist(open.id)) { viewModel.artistTracks(open.id) }
            },
            onDismiss = { menu = null },
            artwork = { MenuArtwork(open.artworkUri, Lucide.drawable.lucide_ic_user) },
        )

        null -> Unit
    }

    if (showExport) {
        val periodKey = selectedPeriod.name.lowercase()
        ActionSheet(
            onDismiss = { showExport = false },
            header = { SheetTitle(stringResource(R.string.stats_export)) },
        ) {
            ActionGroup {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_file_braces),
                    label = stringResource(R.string.stats_export_json),
                    subtitle = stringResource(R.string.stats_export_json_desc),
                    onClick = {
                        showExport = false
                        jsonLauncher.launch("kitsu_stats_$periodKey.json")
                    },
                )
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_file_spreadsheet),
                    label = stringResource(R.string.stats_export_csv),
                    subtitle = stringResource(R.string.stats_export_csv_desc),
                    onClick = {
                        showExport = false
                        csvLauncher.launch("kitsu_stats_$periodKey.csv")
                    },
                )
            }
        }
    }
}

/**
 * One top: its heading with "show all" once the first rows are full, and the rows, each with the
 * share of the leader's value drawn behind it.
 */
private fun <T> LazyListScope.topSection(
    key: String,
    title: Int,
    rows: List<T>,
    expanded: Boolean,
    onToggle: () -> Unit,
    weight: (T) -> Float,
    rowKey: (T) -> Any,
    row: @Composable (index: Int, entry: T, share: Float) -> Unit,
) {
    if (rows.isEmpty()) return
    item(key = "${key}_header") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (expanded || rows.size >= COLLAPSED_ROWS) {
                TextButton(onClick = onToggle) {
                    Text(stringResource(if (expanded) R.string.action_collapse else R.string.search_show_all))
                }
            }
        }
    }
    val leader = rows.maxOf(weight).takeIf { it > 0f } ?: 1f
    itemsIndexed(rows, key = { _, entry -> rowKey(entry) }, contentType = { _, _ -> key }) { index, entry ->
        row(index, entry, weight(entry) / leader)
    }
}

@Composable
private fun SummaryTiles(summary: PeriodSummary?, libraryTracks: Int) {
    val current = summary?.current
    val previous = summary?.previous
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryTile(
                title = stringResource(R.string.stats_time),
                value = listeningTimeLabel(current?.listenedMs ?: 0L),
                icon = lucide(Lucide.drawable.lucide_ic_headphones),
                change = current?.let { percentChange(it.listenedMs, previous?.listenedMs) },
                modifier = Modifier.weight(1f),
            )
            SummaryTile(
                title = stringResource(R.string.stats_plays),
                value = (current?.plays ?: 0).toString(),
                icon = lucide(Lucide.drawable.lucide_ic_play),
                change = current?.let { percentChange(it.plays.toLong(), previous?.plays?.toLong()) },
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryTile(
                title = stringResource(R.string.stats_tracks),
                value = (current?.uniqueTracks ?: 0).toString(),
                icon = lucide(Lucide.drawable.lucide_ic_music),
                change = current?.let {
                    percentChange(it.uniqueTracks.toLong(), previous?.uniqueTracks?.toLong())
                },
                caption = stringResource(R.string.stats_of_library, libraryTracks),
                modifier = Modifier.weight(1f),
            )
            SummaryTile(
                title = stringResource(R.string.stats_per_day),
                value = listeningTimeLabel(current?.averagePerDayMs ?: 0L),
                icon = lucide(Lucide.drawable.lucide_ic_calendar),
                change = current?.let { percentChange(it.averagePerDayMs, previous?.averagePerDayMs) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** A total with its change against the same stretch before; [change] is null when nothing compares. */
@Composable
private fun SummaryTile(
    title: String,
    value: String,
    icon: ImageVector,
    change: Int?,
    modifier: Modifier = Modifier,
    caption: String? = null,
) {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XL),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.weight(1f))
                if (change != null) DeltaPill(change)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                text = caption?.let { "$title · $it" } ?: title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DeltaPill(change: Int) {
    val scheme = MaterialTheme.colorScheme
    val (text, color) = when {
        change > 0 -> "↑ $change%" to scheme.primary
        change < 0 -> "↓ ${-change}%" to scheme.error
        else -> "0%" to scheme.onSurfaceVariant
    }
    val description = stringResource(R.string.stats_change_description, change)
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier.semantics { contentDescription = description },
    )
}

@Composable
private fun TimelineCard(timeline: ListeningTimeline) {
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val zone = remember { ZoneId.systemDefault() }
    val buckets = timeline.buckets
    val shown = remember(buckets.size) { labelledBars(buckets.size) }
    val labels = buckets.mapIndexed { index, bucket ->
        if (index in shown) bucketLabel(bucket.startMs, timeline.unit, zone, locale) else ""
    }
    val hours = resources.getString(R.string.home_stats_hours)
    val minutes = resources.getString(R.string.home_stats_minutes)
    Surface(shape = RoundedCornerShape(KitsuRadius.XL), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.stats_timeline),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(modifier = Modifier.height(4.dp))
            ListeningBarChart(
                values = buckets.map { it.listenedMs.toFloat() },
                labels = labels,
                accentIndex = buckets.lastIndex,
                describe = { index ->
                    val bucket = buckets[index]
                    val time = timeLabel(bucket.listenedMs, hours, minutes)
                    val plays = resources.getQuantityString(R.plurals.stats_play_count, bucket.plays, bucket.plays)
                    "${bucketLabel(bucket.startMs, timeline.unit, zone, locale)}: $time · $plays"
                },
            )
        }
    }
}

private fun timeLabel(ms: Long, hourSuffix: String, minuteSuffix: String): String {
    val hours = ms / MS_PER_HOUR
    val minutes = (ms % MS_PER_HOUR) / MS_PER_MINUTE
    return if (hours > 0) "$hours$hourSuffix $minutes$minuteSuffix" else "$minutes$minuteSuffix"
}

@Composable
private fun valueLabel(byTime: Boolean, listenedMs: Long, plays: Int): String =
    if (byTime) listeningTimeLabel(listenedMs) else pluralStringResource(R.plurals.stats_play_count, plays, plays)

/** One line of a top: the place, a picture, two lines of text and its value, over its share bar. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RankedRow(
    rank: Int,
    title: String,
    subtitle: String,
    value: String,
    share: Float,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    picture: @Composable () -> Unit,
) {
    val barColor = MaterialTheme.colorScheme.primary.copy(alpha = SHARE_ALPHA)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.M))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClick?.let { stringResource(R.string.action_more) },
            )
            .drawBehind {
                drawRoundRect(
                    color = barColor,
                    size = Size(size.width * share.coerceIn(0f, 1f), size.height),
                    cornerRadius = CornerRadius(12.dp.toPx()),
                )
            }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$rank",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(28.dp),
        )
        picture()
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Cover(artworkUri: String?, @DrawableRes fallbackIcon: Int) {
    if (artworkUri != null) {
        AsyncImage(
            model = artworkUri,
            contentDescription = null,
            modifier = Modifier
                .size(RANKED_PICTURE_SIZE)
                .clip(RoundedCornerShape(KitsuRadius.S)),
            contentScale = ContentScale.Crop,
        )
    } else {
        Icon(
            imageVector = lucide(fallbackIcon),
            contentDescription = null,
            modifier = Modifier.size(RANKED_PICTURE_SIZE).padding(8.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MenuArtwork(artworkUri: String?, @DrawableRes fallbackIcon: Int) {
    if (artworkUri != null) {
        AsyncImage(
            model = artworkUri,
            contentDescription = null,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(KitsuRadius.TILE)),
            contentScale = ContentScale.Crop,
        )
    } else {
        CollectionMenuIcon(fallbackIcon)
    }
}

private val RANKED_PICTURE_SIZE = 44.dp
private const val COLLAPSED_ROWS = 10
private const val SHARE_ALPHA = 0.12f
private const val MS_PER_HOUR = 3_600_000L
private const val MS_PER_MINUTE = 60_000L
