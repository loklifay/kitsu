package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.service.cast.CastConnection
import dev.loklifay.kitsu.service.cast.CastDevice
import dev.loklifay.kitsu.service.cast.CastDeviceKind
import dev.loklifay.kitsu.service.cast.CastRoutesState
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.ValueSlider
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(
    routes: CastRoutesState,
    nowPlaying: String?,
    onConnect: (CastDevice) -> Unit,
    onDisconnect: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetTitle(stringResource(R.string.cast_title))
            when (val connection = routes.connection) {
                is CastConnection.Connected -> ConnectedCard(connection, nowPlaying, onVolumeChange, onDisconnect)
                is CastConnection.Connecting -> ConnectingCard(connection.device, onDisconnect)
                CastConnection.None -> DeviceList(routes.devices, onConnect)
            }
        }
    }
}

@Composable
private fun ConnectedCard(
    connection: CastConnection.Connected,
    nowPlaying: String?,
    onVolumeChange: (Int) -> Unit,
    onDisconnect: () -> Unit,
) {
    DeviceCard(
        device = connection.device,
        status = stringResource(R.string.cast_connected),
        trailing = null,
    ) {
        if (nowPlaying != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_audio_lines),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = nowPlaying,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        connection.volume?.let { volume ->
            CastVolume(volume = volume, maxVolume = connection.maxVolume, onVolumeChange = onVolumeChange)
        }
        FilledTonalButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_unplug),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.cast_disconnect))
        }
    }
}

@Composable
private fun ConnectingCard(device: CastDevice, onCancel: () -> Unit) {
    DeviceCard(
        device = device,
        status = stringResource(R.string.cast_connecting),
        trailing = { CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp) },
    ) {
        FilledTonalButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_x),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.action_cancel))
        }
    }
}

@Composable
private fun DeviceCard(
    device: CastDevice,
    status: String,
    trailing: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XL),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        imageVector = lucide(device.kind.icon()),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                    )
                    Text(
                        text = stringResource(device.kind.label()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.6f),
                    )
                }
                trailing?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun CastVolume(volume: Int, maxVolume: Int, onVolumeChange: (Int) -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val dragged by interactionSource.collectIsDraggedAsState()
    var position by remember { mutableFloatStateOf(volume.toFloat()) }
    val volumeLabel = stringResource(R.string.cast_volume)
    // The receiver echoes every step back; while a finger is on the slider the echoes are ignored.
    LaunchedEffect(volume) { if (!dragged) position = volume.toFloat() }

    val top = maxVolume.coerceAtLeast(1)
    fun step(delta: Int) {
        val next = (position.roundToInt() + delta).coerceIn(0, top)
        position = next.toFloat()
        onVolumeChange(next)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { step(-1) }, enabled = position > 0f) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_volume_1),
                contentDescription = stringResource(R.string.cast_volume_down),
                modifier = Modifier.size(20.dp),
            )
        }
        ValueSlider(
            value = position,
            onValueChange = {
                position = it
                onVolumeChange(it.toInt())
            },
            valueRange = 0f..top.toFloat(),
            interactionSource = interactionSource,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = volumeLabel },
        )
        IconButton(onClick = { step(1) }, enabled = position < top) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_volume_2),
                contentDescription = stringResource(R.string.cast_volume_up),
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = "${(position / top * PERCENT).roundToInt()}%",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.widthIn(min = PERCENT_LABEL_WIDTH),
        )
    }
}

/** After a search finds nothing for a while, offers to search again. */
@Composable
private fun DeviceList(devices: List<CastDevice>, onConnect: (CastDevice) -> Unit) {
    var searchRound by remember { mutableIntStateOf(0) }
    var gaveUp by remember { mutableStateOf(false) }
    LaunchedEffect(searchRound, devices.isEmpty()) {
        gaveUp = false
        if (devices.isNotEmpty()) return@LaunchedEffect
        delay(SEARCH_TIMEOUT_MS)
        gaveUp = true
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (devices.isEmpty() && gaveUp) {
            EmptyState(
                icon = lucide(Lucide.drawable.lucide_ic_cast),
                message = stringResource(R.string.cast_nothing_found),
            ) {
                EmptyStateAction(
                    label = stringResource(R.string.cast_search_again),
                    onClick = { searchRound++ },
                    icon = Lucide.drawable.lucide_ic_refresh_cw,
                )
            }
        } else if (devices.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(14.dp))
                Text(text = stringResource(R.string.cast_searching), style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            GroupLabel(stringResource(R.string.cast_nearby_devices))
            ActionGroup {
                devices.forEach { device -> DeviceRow(device, onClick = { onConnect(device) }) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_wifi),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.cast_same_network_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeviceRow(device: CastDevice, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(device.kind.icon()),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(device.kind.label()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun CastDeviceKind.label(): Int = when (this) {
    CastDeviceKind.TV -> R.string.cast_kind_tv
    CastDeviceKind.SPEAKER -> R.string.cast_kind_speaker
    CastDeviceKind.GROUP -> R.string.cast_kind_group
    CastDeviceKind.OTHER -> R.string.cast_kind_other
}

private const val SEARCH_TIMEOUT_MS = 15_000L
private const val PERCENT = 100f
private val PERCENT_LABEL_WIDTH = 40.dp

internal fun CastDeviceKind.icon(): Int = when (this) {
    CastDeviceKind.TV -> Lucide.drawable.lucide_ic_tv
    CastDeviceKind.SPEAKER -> Lucide.drawable.lucide_ic_speaker
    CastDeviceKind.GROUP -> Lucide.drawable.lucide_ic_boxes
    CastDeviceKind.OTHER -> Lucide.drawable.lucide_ic_cast
}
