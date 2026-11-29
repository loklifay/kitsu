package dev.loklifay.kitsu.ui.screens.home.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.OnAir
import dev.loklifay.kitsu.ui.viewmodels.RadioViewModel

/** The saved streams on Home. The section is off by default, so with none saved it offers an "add a station" button. */
@Composable
fun RadioSection(
    stations: List<RadioStation>,
    onAir: OnAir?,
    onOpenAll: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RadioViewModel = hiltViewModel(),
) {
    var menuStation by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val deleteStation = rememberStationDeleter(viewModel)

    if (stations.isEmpty()) {
        EmptyStateAction(
            label = stringResource(R.string.radio_add),
            icon = Lucide.drawable.lucide_ic_plus,
            primary = false,
            onClick = onOpenAll,
            modifier = modifier
                .padding(horizontal = 16.dp)
                .width(IntrinsicSize.Max),
        )
    } else {
        LazyRow(
            modifier = modifier,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(stations, key = { it.id }) { station ->
                StationCard(
                    station = station,
                    onAir = onAir?.takeIf { it.stationId == station.id },
                    onClick = { viewModel.play(station) },
                    onLongClick = { menuStation = station.id },
                )
            }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StationCard(station: RadioStation, onAir: OnAir?, onClick: () -> Unit, onLongClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(KitsuRadius.XL)
    Surface(
        shape = shape,
        color = if (onAir != null) scheme.primaryContainer else scheme.surfaceContainerLow,
        modifier = Modifier
            .width(CARD_WIDTH)
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onClickLabel = stringResource(R.string.action_play),
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(R.string.radio_station_actions),
            ),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StationAvatar(station)
                Spacer(modifier = Modifier.weight(1f))
                if (onAir != null) OnAirBars(playing = onAir.playing, color = scheme.onPrimaryContainer)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = station.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (onAir != null) scheme.onPrimaryContainer else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (onAir != null) {
                Text(
                    text = stringResource(R.string.radio_live),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private val CARD_WIDTH = 140.dp
