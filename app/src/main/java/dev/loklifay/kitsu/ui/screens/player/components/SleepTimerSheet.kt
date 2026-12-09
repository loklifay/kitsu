package dev.loklifay.kitsu.ui.screens.player.components

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.SleepTimerMode
import dev.loklifay.kitsu.domain.service.SleepTimerState
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.KitsuSwitch
import dev.loklifay.kitsu.ui.components.common.NumberWheel
import dev.loklifay.kitsu.ui.components.common.PresetRow
import dev.loklifay.kitsu.ui.components.common.RulerPicker
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.SleepTimerSetup
import dev.loklifay.kitsu.ui.viewmodels.SleepTimerSetupMode
import dev.loklifay.kitsu.util.formatDuration
import java.util.Date
import kotlinx.coroutines.flow.StateFlow

/** [timerState] ticks every second, so only this sheet collects it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    timerState: StateFlow<SleepTimerState>,
    lastSetup: SleepTimerSetup,
    onStart: (SleepTimerSetup) -> Unit,
    onExtend: (minutes: Int) -> Unit,
    onExtendTracks: (tracks: Int) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    currentTrackTitle: String?,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    onTick: () -> Unit = {},
) {
    val state by timerState.collectAsStateWithLifecycle()
    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_timer),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                SheetTitle(stringResource(R.string.sleep_timer_title))
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (state.isActive) {
                ActiveTimerContent(
                    timerState = state,
                    onExtend = onExtend,
                    onExtendTracks = onExtendTracks,
                    onCancel = onCancel,
                )
            } else {
                TimerSetupContent(
                    initial = lastSetup,
                    onStart = onStart,
                    currentTrackTitle = currentTrackTitle,
                    positionFlow = positionFlow,
                    durationMs = durationMs,
                    onTick = onTick,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveTimerContent(
    timerState: SleepTimerState,
    onExtend: (Int) -> Unit,
    onExtendTracks: (Int) -> Unit,
    onCancel: () -> Unit,
) {
    val countingTracks = timerState.mode == SleepTimerMode.AFTER_TRACKS
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CountdownRing(progress = if (countingTracks) 1f else timerState.progress) {
            Text(
                text = when (timerState.mode) {
                    SleepTimerMode.COUNTDOWN -> timerState.formattedRemaining

                    SleepTimerMode.AFTER_TRACKS -> pluralStringResource(
                        R.plurals.tracks_count,
                        timerState.tracksRemaining,
                        timerState.tracksRemaining,
                    )
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                timerState.isFadingOut -> stringResource(R.string.sleep_timer_fading)
                countingTracks -> stringResource(R.string.sleep_timer_stops_after_tracks)
                else -> stringResource(R.string.sleep_timer_stops_at, clockAfter(timerState.remainingMs))
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.action_extend),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            val steps = if (countingTracks) EXTEND_TRACK_STEPS else EXTEND_MINUTE_STEPS
            steps.forEach { step ->
                KitsuChip(
                    label = if (countingTracks) {
                        pluralStringResource(R.plurals.sleep_timer_extend_tracks, step, step)
                    } else {
                        stringResource(R.string.sleep_timer_extend_min, step)
                    },
                    selected = false,
                    onClick = { if (countingTracks) onExtendTracks(step) else onExtend(step) },
                    icon = Lucide.drawable.lucide_ic_plus,
                    role = Role.Button,
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        FilledTonalButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_timer_off),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.sleep_timer_cancel))
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(
                if (countingTracks) R.string.sleep_timer_shake_hint_tracks else R.string.sleep_timer_shake_hint,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CountdownRing(progress: Float, content: @Composable () -> Unit) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent = MaterialTheme.colorScheme.primary
    Box(modifier = Modifier.size(RING_SIZE), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = RING_STROKE.toPx(), cap = StrokeCap.Round)
            drawArc(color = track, startAngle = 0f, sweepAngle = FULL_CIRCLE, useCenter = false, style = stroke)
            drawArc(
                color = accent,
                startAngle = RING_START,
                sweepAngle = FULL_CIRCLE * progress.coerceIn(0f, 1f),
                useCenter = false,
                style = stroke,
            )
        }
        content()
    }
}

@Composable
private fun clockAfter(millisFromNow: Long): String {
    val context = LocalContext.current
    // The 12/24-hour flag is a ContentResolver query; read it once, not on every tick.
    val format = remember(context) { DateFormat.getTimeFormat(context) }
    return format.format(Date(System.currentTimeMillis() + millisFromNow))
}

@Composable
private fun TimerSetupContent(
    initial: SleepTimerSetup,
    onStart: (SleepTimerSetup) -> Unit,
    currentTrackTitle: String?,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    onTick: () -> Unit,
) {
    var mode by rememberSaveable(initial) { mutableStateOf(initial.mode) }
    var hours by remember(initial) { mutableIntStateOf(initial.minutes / MINUTES_PER_HOUR) }
    var minutes by remember(initial) { mutableIntStateOf(initial.minutes % MINUTES_PER_HOUR) }
    var trackCount by remember(initial) { mutableIntStateOf(initial.tracks.coerceIn(1, MAX_TRACK_COUNT)) }
    var fadeEnabled by remember(initial) { mutableStateOf(initial.fadeSec > 0) }
    var fadeSec by remember(initial) {
        mutableIntStateOf(if (initial.fadeSec > 0) initial.fadeSec else DEFAULT_FADE_SEC)
    }
    val totalMinutes = hours * MINUTES_PER_HOUR + minutes

    val modePane: @Composable () -> Unit = {
        TimerModeSelector(mode = mode, onModeChange = { mode = it })
        Spacer(modifier = Modifier.height(12.dp))
        // Every mode gets the wheels' height so switching segments does not resize the sheet.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(MODE_PANE_HEIGHT),
            contentAlignment = Alignment.Center,
        ) {
            when (mode) {
                SleepTimerSetupMode.TRACKS -> TrackCountWheel(
                    trackCount = trackCount,
                    onTrackCountChange = { trackCount = it },
                    onTick = onTick,
                )

                SleepTimerSetupMode.END_OF_TRACK -> EndOfTrackPane(
                    trackTitle = currentTrackTitle,
                    positionFlow = positionFlow,
                    durationMs = durationMs,
                )

                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val resources = LocalResources.current
                    PresetRow(
                        presets = MINUTE_PRESETS,
                        selected = totalMinutes,
                        label = { resources.getString(R.string.sleep_timer_preset_min, it) },
                        onSelect = { preset ->
                            hours = preset / MINUTES_PER_HOUR
                            minutes = preset % MINUTES_PER_HOUR
                        },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    DurationWheels(
                        hours = hours,
                        minutes = minutes,
                        onHoursChange = { hours = it },
                        onMinutesChange = { minutes = it },
                        onTick = onTick,
                    )
                }
            }
        }
    }
    val startButton: @Composable () -> Unit = {
        Button(
            onClick = {
                onStart(
                    SleepTimerSetup(
                        mode = mode,
                        minutes = totalMinutes,
                        tracks = trackCount,
                        fadeSec = if (fadeEnabled) fadeSec else 0,
                    ),
                )
            },
            enabled = mode != SleepTimerSetupMode.TIME || totalMinutes > 0,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_timer),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.action_start))
        }
        if (mode == SleepTimerSetupMode.TIME && totalMinutes > 0) {
            Text(
                text = stringResource(
                    R.string.sleep_timer_stops_at,
                    clockAfter(totalMinutes * MILLIS_PER_MINUTE),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
            )
        }
    }
    val fadeOut: @Composable () -> Unit = {
        FadeOutSetting(
            enabled = fadeEnabled,
            onEnabledChange = { fadeEnabled = it },
            durationSec = fadeSec,
            onDurationChange = { fadeSec = it },
            onTick = onTick,
        )
    }

    if (LocalWideLayout.current) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) { modePane() }
            Column(modifier = Modifier.weight(1f)) {
                fadeOut()
                Spacer(modifier = Modifier.height(16.dp))
                startButton()
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            modePane()
            Spacer(modifier = Modifier.height(16.dp))
            fadeOut()
            Spacer(modifier = Modifier.height(16.dp))
            startButton()
        }
    }
}

private val SETUP_MODES = listOf(SleepTimerSetupMode.TIME, SleepTimerSetupMode.TRACKS, SleepTimerSetupMode.END_OF_TRACK)

@Composable
private fun TimerModeSelector(mode: String, onModeChange: (String) -> Unit) {
    SlidingSegmentedControl(
        options = SETUP_MODES.map { entry ->
            stringResource(
                when (entry) {
                    SleepTimerSetupMode.TRACKS -> R.string.sleep_timer_mode_tracks
                    SleepTimerSetupMode.END_OF_TRACK -> R.string.sleep_timer_end_of_track
                    else -> R.string.sleep_timer_mode_time
                },
            )
        },
        icons = SETUP_MODES.map { entry ->
            lucide(
                when (entry) {
                    SleepTimerSetupMode.TRACKS -> Lucide.drawable.lucide_ic_list_music
                    SleepTimerSetupMode.END_OF_TRACK -> Lucide.drawable.lucide_ic_disc_3
                    else -> Lucide.drawable.lucide_ic_clock
                },
            )
        },
        selectedIndex = SETUP_MODES.indexOf(mode).coerceAtLeast(0),
        onSelect = { onModeChange(SETUP_MODES[it]) },
    )
}

@Composable
private fun DurationWheels(
    hours: Int,
    minutes: Int,
    onHoursChange: (Int) -> Unit,
    onMinutesChange: (Int) -> Unit,
    onTick: () -> Unit,
) {
    val hourValues = remember { (0..MAX_HOURS).toList() }
    val minuteValues = remember { (0..<MINUTES_PER_HOUR).toList() }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NumberWheel(
            values = hourValues,
            value = hours,
            onValueChange = onHoursChange,
            onTick = onTick,
            modifier = Modifier.width(WHEEL_WIDTH),
            cyclic = true,
        )
        WheelUnitLabel(stringResource(R.string.sleep_timer_hour_short))
        Spacer(modifier = Modifier.width(20.dp))
        NumberWheel(
            values = minuteValues,
            value = minutes,
            onValueChange = onMinutesChange,
            onTick = onTick,
            modifier = Modifier.width(WHEEL_WIDTH),
            cyclic = true,
        )
        WheelUnitLabel(stringResource(R.string.sleep_timer_min))
    }
}

@Composable
private fun TrackCountWheel(trackCount: Int, onTrackCountChange: (Int) -> Unit, onTick: () -> Unit) {
    val values = remember { (1..MAX_TRACK_COUNT).toList() }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NumberWheel(
            values = values,
            value = trackCount,
            onValueChange = onTrackCountChange,
            onTick = onTick,
            format = { it.toString() },
            modifier = Modifier.width(WHEEL_WIDTH),
        )
        WheelUnitLabel(pluralStringResource(R.plurals.sleep_timer_tracks_unit, trackCount))
    }
}

@Composable
private fun EndOfTrackPane(trackTitle: String?, positionFlow: StateFlow<Long>, durationMs: Long) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.XL))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_music),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(32.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        TrackRemaining(positionFlow = positionFlow, durationMs = durationMs)
        if (trackTitle != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = trackTitle,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.sleep_timer_end_of_track_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** A leaf of its own: the position ticks four times a second and recomposes only this text. */
@Composable
private fun TrackRemaining(positionFlow: StateFlow<Long>, durationMs: Long) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    Text(
        text = stringResource(
            R.string.sleep_timer_track_remaining,
            (durationMs - positionMs).coerceAtLeast(0L).formatDuration(),
        ),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun FadeOutSetting(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    durationSec: Int,
    onDurationChange: (Int) -> Unit,
    onTick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.L))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = enabled, role = Role.Switch, onValueChange = onEnabledChange)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_volume_1),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.sleep_timer_fade_out),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = if (enabled) {
                        stringResource(R.string.sleep_timer_fade_sec, durationSec)
                    } else {
                        stringResource(R.string.sleep_timer_fade_hint)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            // The row is the switch; this one only shows its state.
            KitsuSwitch(checked = enabled, onCheckedChange = null)
        }

        if (enabled) {
            val resources = LocalResources.current
            RulerPicker(
                range = FADE_RANGE,
                value = durationSec,
                onValueChange = onDurationChange,
                label = stringResource(R.string.sleep_timer_fade_out),
                valueText = { resources.getString(R.string.sleep_timer_fade_value, it) },
                onTick = onTick,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun WheelUnitLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp),
    )
}

private val EXTEND_MINUTE_STEPS = listOf(5, 10, 15, 30)
private val EXTEND_TRACK_STEPS = listOf(1, 2, 3, 5)
private val MINUTE_PRESETS = listOf(15, 30, 45, 60, 90)
private val FADE_RANGE = 5..60

private const val MINUTES_PER_HOUR = 60
private const val MILLIS_PER_MINUTE = 60_000L
private const val MAX_HOURS = 12
private const val MAX_TRACK_COUNT = 99
private const val DEFAULT_FADE_SEC = 30
private val WHEEL_WIDTH = 72.dp

private val MODE_PANE_HEIGHT = 276.dp
private val RING_SIZE = 168.dp
private val RING_STROKE = 8.dp
private const val FULL_CIRCLE = 360f
private const val RING_START = -90f
