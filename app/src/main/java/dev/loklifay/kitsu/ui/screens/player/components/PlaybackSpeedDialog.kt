package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.DeviceProfileLimits
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.KitsuSwitch
import dev.loklifay.kitsu.ui.components.common.NumberWheel
import dev.loklifay.kitsu.ui.components.common.PresetRow
import dev.loklifay.kitsu.ui.components.common.RulerPicker
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Media3 takes pitch as a frequency ratio; the dialog shows semitones. */
fun pitchOfSemitones(semitones: Int): Float = 2f.pow(semitones / SEMITONES_PER_OCTAVE)

fun semitonesOfPitch(pitch: Float): Int =
    if (pitch <= 0f) 0 else (SEMITONES_PER_OCTAVE * ln(pitch.toDouble()) / ln(2.0)).roundToInt()

fun speedText(percent: Int): String = (percent / PERCENT).toString().removeSuffix(".0")

/** Whose pair the dialog edits: a library track by id, anything else by where it plays from. */
data class SpeedDialogOwner(val trackId: Long?, val filePath: String?) {
    companion object {
        fun of(track: Track?) = SpeedDialogOwner(track?.id?.takeIf { it > 0 }, track?.filePath)
    }
}

/**
 * The dialog for the item it was opened on: once another plays it closes, since its values and its
 * "remember for this track" were read from the one before.
 */
@Composable
fun PlaybackSpeedHost(
    owner: SpeedDialogOwner,
    playing: SpeedDialogOwner,
    speed: Float,
    pitch: Float,
    keptTrackIds: Set<Long>,
    onApply: (speed: Float, pitch: Float, keepForTrackId: Long?, currentTrackId: Long?) -> Unit,
    onClose: () -> Unit,
    onTick: () -> Unit = {},
) {
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(playing) { if (playing != owner) close() }
    if (playing != owner) return
    val trackId = owner.trackId
    PlaybackSpeedDialog(
        initialSpeedPercent = (speed * PERCENT).roundToInt(),
        initialSemitones = semitonesOfPitch(pitch),
        initiallyRemembered = trackId != null && trackId in keptTrackIds,
        canRemember = trackId != null,
        onConfirm = { percent, semitones, keep ->
            onClose()
            onApply(percent / PERCENT, pitchOfSemitones(semitones), trackId?.takeIf { keep }, trackId)
        },
        onDismiss = onClose,
        onTick = onTick,
    )
}

/** With [canRemember] the speed/pitch pair can be kept for one track; other tracks play at the global speed. */
@Composable
fun PlaybackSpeedDialog(
    initialSpeedPercent: Int,
    initialSemitones: Int,
    initiallyRemembered: Boolean,
    canRemember: Boolean,
    onConfirm: (speedPercent: Int, semitones: Int, rememberForTrack: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onTick: () -> Unit = {},
) {
    val resources = LocalResources.current
    var speed by remember {
        mutableIntStateOf(
            initialSpeedPercent.coerceIn(DeviceProfileLimits.MIN_SPEED_PERCENT, DeviceProfileLimits.MAX_SPEED_PERCENT),
        )
    }
    var semitones by remember { mutableIntStateOf(initialSemitones.coerceIn(PITCH_RANGE)) }
    var rememberForTrack by remember { mutableStateOf(initiallyRemembered && canRemember) }
    val speedValues = remember {
        (
            DeviceProfileLimits.MIN_SPEED_PERCENT..DeviceProfileLimits.MAX_SPEED_PERCENT step
                SPEED_STEP_PERCENT
            ).toList()
    }

    KitsuDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.player_speed_and_pitch),
        confirm = DialogAction(stringResource(R.string.common_apply)) { onConfirm(speed, semitones, rememberForTrack) },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NumberWheel(
                values = speedValues,
                value = speed,
                onValueChange = { speed = it },
                modifier = Modifier.width(WHEEL_WIDTH),
                onTick = onTick,
                format = ::speedText,
                parse = { typed -> typed.replace(',', '.').toFloatOrNull()?.let { (it * PERCENT).roundToInt() } },
            )
            Text(
                text = "×",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        PresetRow(
            presets = SPEED_PRESETS_PERCENT,
            selected = speed,
            label = { "${speedText(it)}×" },
            onSelect = { speed = it },
        )
        Spacer(modifier = Modifier.height(16.dp))
        RulerPicker(
            range = PITCH_RANGE,
            value = semitones,
            onValueChange = { semitones = it },
            label = stringResource(R.string.player_pitch),
            majorEvery = SEMITONES_PER_OCTAVE.toInt() / 2,
            valueText = { value ->
                when {
                    value > 0 -> resources.getString(R.string.player_pitch_up, value)
                    value < 0 -> resources.getString(R.string.player_pitch_down, -value)
                    else -> resources.getString(R.string.player_pitch_original)
                }
            },
            onTick = onTick,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(KitsuRadius.L))
                .toggleable(
                    value = rememberForTrack,
                    enabled = canRemember,
                    role = Role.Switch,
                    onValueChange = { rememberForTrack = it },
                )
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.player_speed_remember),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canRemember) 1f else DISABLED_ALPHA),
                modifier = Modifier.weight(1f),
            )
            KitsuSwitch(checked = rememberForTrack, onCheckedChange = null, enabled = canRemember)
        }
    }
}

private const val PERCENT = 100f
private const val SPEED_STEP_PERCENT = 5
private val SPEED_PRESETS_PERCENT = listOf(75, 100, 125, 150, 200)
private val PITCH_RANGE = -12..12
private const val SEMITONES_PER_OCTAVE = 12f
private const val DISABLED_ALPHA = 0.38f
private val WHEEL_WIDTH = 88.dp
