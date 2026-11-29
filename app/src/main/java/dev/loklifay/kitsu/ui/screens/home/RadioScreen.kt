package dev.loklifay.kitsu.ui.screens.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.playlist.PLAYLIST_MIME_TYPES
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.home.components.OnAirBars
import dev.loklifay.kitsu.ui.screens.home.components.StationAvatar
import dev.loklifay.kitsu.ui.screens.home.components.StationDialog
import dev.loklifay.kitsu.ui.screens.home.components.StationMenu
import dev.loklifay.kitsu.ui.screens.home.components.rememberStationDeleter
import dev.loklifay.kitsu.ui.viewmodels.OnAir
import dev.loklifay.kitsu.ui.viewmodels.RadioViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The saved streams: play, add, reorder, edit and delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadioScreen(onNavigateBack: () -> Unit = {}, viewModel: RadioViewModel = hiltViewModel()) {
    val stations by viewModel.stations.collectAsStateWithLifecycle()
    val onAir by viewModel.onAir.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var menuStation by rememberSaveable { mutableStateOf<Long?>(null) }
    val deleteStation = rememberStationDeleter(viewModel)

    val resources = LocalResources.current
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importStations)
    }
    LaunchedEffect(Unit) {
        viewModel.importResults.collect { result ->
            if (result == null) {
                ToastManager.show(resources.getString(R.string.radio_import_failed), ToastType.ERROR)
            } else {
                ToastManager.show(
                    resources.getString(R.string.radio_import_result, result.added, result.skipped),
                    if (result.added > 0) ToastType.SUCCESS else ToastType.WARNING,
                )
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.radio_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { importLauncher.launch(PLAYLIST_MIME_TYPES) }) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_file_down),
                            contentDescription = stringResource(R.string.radio_import),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (stations.isNotEmpty()) {
                FloatingActionButton(
                    onClick = { adding = true },
                    modifier = Modifier.padding(bottom = LocalBottomOverlayPadding.current),
                ) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_plus),
                        contentDescription = stringResource(R.string.radio_add),
                    )
                }
            }
        },
    ) { padding ->
        val contentModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        if (stations.isEmpty()) {
            Box(modifier = contentModifier, contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = lucide(Lucide.drawable.lucide_ic_radio),
                    message = stringResource(R.string.radio_empty),
                ) {
                    EmptyStateAction(
                        label = stringResource(R.string.radio_add),
                        icon = Lucide.drawable.lucide_ic_plus,
                        onClick = { adding = true },
                    )
                    EmptyStateAction(
                        label = stringResource(R.string.radio_import_file),
                        icon = Lucide.drawable.lucide_ic_file_down,
                        primary = false,
                        onClick = { importLauncher.launch(PLAYLIST_MIME_TYPES) },
                    )
                }
            }
        } else {
            StationList(
                stations = stations,
                onAir = onAir,
                onPlay = viewModel::play,
                onMore = { menuStation = it.id },
                onOrderChange = viewModel::reorder,
                modifier = contentModifier,
            )
        }
    }

    stations.firstOrNull { it.id == menuStation }?.let { station ->
        StationMenu(
            station = station,
            onDismiss = { menuStation = null },
            onPlay = { viewModel.play(station) },
            onRename = { editing = station.id },
            onDelete = { deleteStation(station) },
        )
    }

    if (adding) {
        StationDialog(
            title = stringResource(R.string.radio_add),
            initial = null,
            isValidUrl = viewModel::isValidUrl,
            onDismiss = { adding = false },
            onConfirm = { name, url ->
                viewModel.addStation(name, url)
                adding = false
            },
        )
    }

    stations.firstOrNull { it.id == editing }?.let { station ->
        StationDialog(
            title = stringResource(R.string.radio_edit),
            initial = station,
            isValidUrl = viewModel::isValidUrl,
            isUrlTaken = { url -> stations.any { it.id != station.id && it.url == url } },
            onDismiss = { editing = null },
            onConfirm = { name, url ->
                viewModel.updateStation(station.id, name, url)
                editing = null
            },
        )
    }
}

/** Drag by the grip to reorder; the order is written once the finger lifts. */
@Composable
private fun StationList(
    stations: List<RadioStation>,
    onAir: OnAir?,
    onPlay: (RadioStation) -> Unit,
    onMore: (RadioStation) -> Unit,
    onOrderChange: (List<Long>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val items = remember(stations) { stations.toMutableStateList() }
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        if (from.index in items.indices && to.index in items.indices) {
            items.apply { add(to.index, removeAt(from.index)) }
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(top = 4.dp, bottom = LocalBottomOverlayPadding.current + FAB_CLEARANCE),
    ) {
        items(items, key = { it.id }) { station ->
            ReorderableItem(reorderState, key = station.id) { isDragging ->
                val elevation by animateDpAsState(if (isDragging) 6.dp else 0.dp, label = "station_drag")
                StationRow(
                    station = station,
                    onAir = onAir?.takeIf { it.stationId == station.id },
                    onPlay = { onPlay(station) },
                    onMore = { onMore(station) },
                    modifier = Modifier
                        .shadow(elevation)
                        .background(MaterialTheme.colorScheme.surface),
                    handle = {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_grip_vertical),
                            contentDescription = stringResource(R.string.radio_reorder),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .draggableHandle(onDragStopped = { onOrderChange(items.map { it.id }) })
                                .padding(12.dp)
                                .size(20.dp),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun StationRow(
    station: RadioStation,
    onAir: OnAir?,
    onPlay: () -> Unit,
    onMore: () -> Unit,
    handle: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val menuLabel = stringResource(R.string.radio_station_actions)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay, onClickLabel = stringResource(R.string.action_play))
            .background(if (onAir != null) scheme.primaryContainer.copy(alpha = ON_AIR_ROW_ALPHA) else scheme.surface)
            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        handle()
        StationAvatar(station)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = station.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (onAir != null) FontWeight.SemiBold else null,
                color = if (onAir != null) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = station.url,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        if (onAir != null) {
            OnAirBars(playing = onAir.playing, modifier = Modifier.padding(horizontal = 8.dp))
        }
        IconButton(onClick = onMore) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                contentDescription = menuLabel,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private const val ON_AIR_ROW_ALPHA = 0.35f

/** Keeps the last row clear of the floating "add" button. */
private val FAB_CLEARANCE = 88.dp
