package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.service.cast.CastConnection
import dev.loklifay.kitsu.service.cast.CastDevice
import dev.loklifay.kitsu.service.cast.CastRoutesState
import dev.loklifay.kitsu.ui.components.common.lucide
import kotlinx.coroutines.flow.StateFlow

/** Shown wherever the Cast SDK works: a device can be asleep until the picker's active scan wakes it. */
@Composable
fun CastButton(
    routes: StateFlow<CastRoutesState>,
    pickerRoutes: StateFlow<CastRoutesState>,
    nowPlaying: String?,
    onConnect: (CastDevice) -> Unit,
    onDisconnect: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by routes.collectAsStateWithLifecycle()
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    when (val connection = state.connection) {
        is CastConnection.Connected ->
            DevicePill(connection.device, connecting = false, onClick = { pickerOpen = true }, modifier)

        is CastConnection.Connecting ->
            DevicePill(connection.device, connecting = true, onClick = { pickerOpen = true }, modifier)

        CastConnection.None -> if (state.supported) {
            IconButton(onClick = { pickerOpen = true }, modifier = modifier) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_cast),
                    contentDescription = stringResource(R.string.cast_open),
                    tint = Color.White.copy(alpha = CONTROL_ALPHA),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }

    if (pickerOpen) {
        val picker by pickerRoutes.collectAsStateWithLifecycle()
        CastSheet(
            routes = picker,
            nowPlaying = nowPlaying,
            onConnect = onConnect,
            onDisconnect = onDisconnect,
            onVolumeChange = onVolumeChange,
            onDismiss = { pickerOpen = false },
        )
    }
}

@Composable
private fun DevicePill(device: CastDevice, connecting: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(
        if (connecting) R.string.cast_connecting_to else R.string.cast_playing_on,
        device.name,
    )
    Surface(
        shape = CircleShape,
        color = if (connecting) Color.Transparent else MaterialTheme.colorScheme.primary,
        contentColor = if (connecting) Color.White else MaterialTheme.colorScheme.onPrimary,
        border = if (connecting) BorderStroke(1.dp, Color.White.copy(alpha = CONTROL_ALPHA)) else null,
        modifier = modifier
            .padding(horizontal = 4.dp)
            .animateContentSize(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = description
                    role = Role.Button
                }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            if (connecting) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Icon(
                    imageVector = lucide(device.kind.icon()),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = device.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = PILL_TEXT_MAX_WIDTH),
            )
        }
    }
}

private const val CONTROL_ALPHA = 0.9f
private val PILL_TEXT_MAX_WIDTH = 140.dp
