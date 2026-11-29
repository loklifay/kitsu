package dev.loklifay.kitsu.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.service.InputEvent
import dev.loklifay.kitsu.service.InputSource
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.segmentShape
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.InputMonitorViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Every press the app sees, live, with its source and the player's reaction. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputMonitorScreen(onNavigateBack: () -> Unit, viewModel: InputMonitorViewModel = hiltViewModel()) {
    val events by viewModel.events.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.input_monitor_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (events.isNotEmpty()) {
                        IconButton(onClick = {
                            val text = events.asReversed().joinToString("\n") { event ->
                                val time = timeFormat.format(Date(event.atMs))
                                "$time ${event.source} ${event.name} ${event.detail}".trim()
                            }
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText(text, text))
                            context.showToast(R.string.file_info_copied, ToastType.SUCCESS)
                        }) {
                            Icon(
                                imageVector = lucide(Lucide.drawable.lucide_ic_copy),
                                contentDescription = stringResource(R.string.action_copy),
                            )
                        }
                        IconButton(onClick = viewModel::clear) {
                            Icon(
                                imageVector = lucide(Lucide.drawable.lucide_ic_trash_2),
                                contentDescription = stringResource(R.string.action_clear),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "pulse") {
                PulseCard(latest = events.firstOrNull(), modifier = Modifier.padding(bottom = 12.dp))
            }
            if (events.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = lucide(Lucide.drawable.lucide_ic_mouse_pointer_click),
                        message = stringResource(R.string.input_monitor_empty),
                    )
                }
            }
            itemsIndexed(events, key = { _, event -> event.id }) { index, event ->
                EventRow(
                    event = event,
                    time = timeFormat.format(Date(event.atMs)),
                    index = index,
                    count = events.size,
                    modifier = Modifier.animateItem(),
                )
            }
            item(key = "bottom") { Spacer(modifier = Modifier.navigationBarsPadding()) }
        }
    }
}

/** Flashes with every new event, so a press is visible from arm's length while the phone lies on the table. */
@Composable
private fun PulseCard(latest: InputEvent?, modifier: Modifier = Modifier) {
    val idle = MaterialTheme.colorScheme.surfaceContainerHigh
    val flash = latest?.source?.let { sourceColor(it) } ?: idle
    val pulse = remember { Animatable(idle) }
    LaunchedEffect(latest?.id) {
        if (latest == null) return@LaunchedEffect
        pulse.snapTo(flash)
        pulse.animateTo(idle, tween(PULSE_MS))
    }

    Surface(
        shape = RoundedCornerShape(KitsuRadius.XXL),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(pulse.value),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = lucide(latest?.source?.iconRes ?: Lucide.drawable.lucide_ic_radar),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = latest?.name ?: "—",
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (latest != null) {
                        Text(
                            text = listOf(stringResource(latest.source.labelRes), latest.detail)
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.input_monitor_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EventRow(event: InputEvent, time: String, index: Int, count: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(segmentShape(index, count))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(sourceColor(event.source)),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = event.name,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOf(stringResource(event.source.labelRes), event.detail)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = time,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Presses in the accent, what the player did in a quiet neutral, so cause and effect read apart. */
@Composable
private fun sourceColor(source: InputSource): Color = when (source) {
    InputSource.ACTIVITY -> MaterialTheme.colorScheme.primary.copy(alpha = ACTIVITY_ALPHA)
    InputSource.SESSION -> MaterialTheme.colorScheme.primary
    InputSource.CONTROLLER -> MaterialTheme.colorScheme.primary.copy(alpha = CONTROLLER_ALPHA)
    InputSource.VOLUME -> MaterialTheme.colorScheme.primary.copy(alpha = VOLUME_ALPHA)
    InputSource.SENSOR -> MaterialTheme.colorScheme.primary.copy(alpha = VOLUME_ALPHA)
    InputSource.PLAYER -> MaterialTheme.colorScheme.outline
}

private val InputSource.labelRes: Int
    get() = when (this) {
        InputSource.ACTIVITY -> R.string.input_source_activity
        InputSource.SESSION -> R.string.input_source_session
        InputSource.CONTROLLER -> R.string.input_source_controller
        InputSource.VOLUME -> R.string.input_source_volume
        InputSource.SENSOR -> R.string.input_source_sensor
        InputSource.PLAYER -> R.string.input_source_player
    }

private val InputSource.iconRes: Int
    get() = when (this) {
        InputSource.ACTIVITY -> Lucide.drawable.lucide_ic_keyboard
        InputSource.SESSION -> Lucide.drawable.lucide_ic_headphones
        InputSource.CONTROLLER -> Lucide.drawable.lucide_ic_monitor_smartphone
        InputSource.VOLUME -> Lucide.drawable.lucide_ic_volume_2
        InputSource.SENSOR -> Lucide.drawable.lucide_ic_smartphone
        InputSource.PLAYER -> Lucide.drawable.lucide_ic_play
    }

private const val PULSE_MS = 700
private const val ACTIVITY_ALPHA = 0.55f
private const val CONTROLLER_ALPHA = 0.8f
private const val VOLUME_ALPHA = 0.7f
