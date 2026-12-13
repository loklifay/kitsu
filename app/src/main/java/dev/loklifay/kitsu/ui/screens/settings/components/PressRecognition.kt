package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.datastore.DEFAULT_HEADSET_LONG_PRESS_MS
import dev.loklifay.kitsu.data.datastore.HeadsetButtonProfile
import dev.loklifay.kitsu.data.datastore.HeadsetButtonSettings
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.domain.service.BluetoothOutput
import dev.loklifay.kitsu.ui.components.common.lucide

/**
 * The click window and the long-press threshold of compatibility mode, each with a press timeline
 * under it that follows the thumb.
 */
@Composable
fun PressTimingSliders(
    clickWindowTitle: String,
    longPressTitle: String,
    settings: HeadsetButtonSettings,
    onClickWindowChange: (Int) -> Unit,
    onLongPressChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val msLabel = stringResource(R.string.bt_ms)
    Column(modifier = modifier.fillMaxWidth()) {
        AnchoredSliderSettingsTile(
            title = clickWindowTitle,
            icon = lucide(Lucide.drawable.lucide_ic_timer),
            value = settings.clickWindowMs,
            range = CLICK_WINDOW_RANGE_MS,
            step = CLICK_WINDOW_STEP_MS,
            snapDistance = CLICK_WINDOW_STEP_MS * 2,
            unitLabel = msLabel,
            anchors = listOf(
                SliderAnchor(FAST_CLICK_WINDOW_MS, stringResource(R.string.bt_timing_fast)),
                SliderAnchor(DEFAULT_CLICK_WINDOW_MS, stringResource(R.string.bt_timing_default)),
                SliderAnchor(SLOW_CLICK_WINDOW_MS, stringResource(R.string.bt_timing_slow)),
            ),
            onValueChange = onClickWindowChange,
            preview = { windowMs ->
                PressTimeline(
                    windowMs = windowMs,
                    longPressMs = settings.longPressMs,
                    focus = TimelineFocus.WINDOW,
                    caption = stringResource(R.string.bt_click_window_hint, windowMs),
                )
            },
        )
        AnchoredSliderSettingsTile(
            title = longPressTitle,
            icon = lucide(Lucide.drawable.lucide_ic_hand),
            value = settings.longPressMs,
            range = LONG_PRESS_RANGE_MS,
            step = LONG_PRESS_STEP_MS,
            unitLabel = msLabel,
            anchors = listOf(
                SliderAnchor(FAST_LONG_PRESS_MS, stringResource(R.string.bt_timing_fast)),
                SliderAnchor(DEFAULT_HEADSET_LONG_PRESS_MS, stringResource(R.string.bt_timing_default)),
                SliderAnchor(SLOW_LONG_PRESS_MS, stringResource(R.string.bt_timing_slow)),
            ),
            onValueChange = onLongPressChange,
            preview = { holdMs ->
                PressTimeline(
                    windowMs = settings.clickWindowMs,
                    longPressMs = holdMs,
                    focus = TimelineFocus.HOLD,
                    caption = stringResource(R.string.bt_long_press_hint, holdMs),
                )
            },
        )
    }
}

/**
 * Whose values the controls below edit. The connected headset is offered even before it has values
 * of its own; the first change creates them, and "reset" hands it back to the general ones.
 */
@Composable
fun HeadsetTargetChips(
    title: String,
    target: String?,
    profiles: Map<String, HeadsetButtonProfile>,
    connected: BluetoothOutput?,
    onSelect: (String?) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val connectedState = connected?.let { stringResource(R.string.bt_headset_target_connected, it.name) }
    val headsets = buildList {
        profiles.forEach { (address, profile) -> add(address to profile.name) }
        if (connected != null && connected.address !in profiles) add(connected.address to connected.name)
    }

    Column(modifier = modifier.fillMaxWidth().settingsSearchTarget(title).padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (target != null && target in profiles) {
                TextButton(onClick = onReset) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_rotate_ccw),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.bt_headset_target_reset))
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TargetChip(
                label = stringResource(R.string.bt_target_all_short),
                icon = Lucide.drawable.lucide_ic_users,
                selected = target == null,
                onClick = { onSelect(null) },
            )
            headsets.forEach { (address, name) ->
                val isConnected = address == connected?.address
                TargetChip(
                    label = name,
                    icon = if (isConnected) {
                        Lucide.drawable.lucide_ic_bluetooth_connected
                    } else {
                        Lucide.drawable.lucide_ic_headphones
                    },
                    selected = target == address,
                    onClick = { onSelect(address) },
                    stateText = connectedState.takeIf { isConnected },
                )
            }
        }
    }
}

@Composable
private fun TargetChip(
    label: String,
    @DrawableRes icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
    stateText: String? = null,
) {
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        label = "target_chip",
    )
    val content = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .then(if (stateText != null) Modifier.semantics { stateDescription = stateText } else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = lucide(icon), contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

private enum class TimelineFocus { WINDOW, HOLD }

/**
 * Both timings on one scale: the window a following press must land in (two taps inside it) and
 * the bar a held key has to outlast. The one being edited is drawn in full colour.
 */
@Composable
private fun PressTimeline(windowMs: Int, longPressMs: Int, focus: TimelineFocus, caption: String) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val rail = MaterialTheme.colorScheme.outlineVariant
    val windowAlpha = if (focus == TimelineFocus.WINDOW) 1f else 0.35f
    val holdAlpha = if (focus == TimelineFocus.HOLD) 1f else 0.35f

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(modifier = Modifier.fillMaxWidth().height(40.dp)) {
            fun x(ms: Int) = size.width * (ms.toFloat() / TIMELINE_MS).coerceIn(0f, 1f)
            val dot = 5.dp.toPx()
            val band = 14.dp.toPx()
            val bar = 6.dp.toPx()
            val windowY = size.height * 0.3f
            val holdY = size.height * 0.8f

            drawLine(rail, Offset(0f, windowY), Offset(size.width, windowY), strokeWidth = 1.dp.toPx())
            drawRoundRect(
                color = primary.copy(alpha = 0.22f * windowAlpha),
                topLeft = Offset(0f, windowY - band / 2),
                size = Size(x(windowMs), band),
                cornerRadius = CornerRadius(band / 2),
            )
            drawCircle(primary.copy(alpha = windowAlpha), dot, Offset(dot, windowY))
            drawCircle(primary.copy(alpha = windowAlpha), dot, Offset(x(windowMs * 2 / 3), windowY))

            drawRoundRect(
                color = tertiary.copy(alpha = holdAlpha),
                topLeft = Offset(0f, holdY - bar / 2),
                size = Size(x(longPressMs), bar),
                cornerRadius = CornerRadius(bar / 2),
            )
            drawLine(
                color = tertiary.copy(alpha = holdAlpha),
                start = Offset(x(longPressMs), holdY - band / 2),
                end = Offset(x(longPressMs), holdY + band / 2),
                strokeWidth = 2.dp.toPx(),
            )
        }
        Text(
            text = caption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private val CLICK_WINDOW_RANGE_MS = PreferenceKeys.INT_RANGES.getValue(PreferenceKeys.EXPERIMENTAL_CLICK_WINDOW)
private val LONG_PRESS_RANGE_MS = PreferenceKeys.INT_RANGES.getValue(PreferenceKeys.HEADSET_LONG_PRESS_MS)
private const val CLICK_WINDOW_STEP_MS = 10
private const val LONG_PRESS_STEP_MS = 50
private const val FAST_CLICK_WINDOW_MS = 250
private val DEFAULT_CLICK_WINDOW_MS = BluetoothPreferences().experimentalClickWindow
private const val SLOW_CLICK_WINDOW_MS = 700
private const val FAST_LONG_PRESS_MS = 400
private const val SLOW_LONG_PRESS_MS = 1000

/** The longest either slider reaches, so both timings share one scale. */
private const val TIMELINE_MS = 1500
