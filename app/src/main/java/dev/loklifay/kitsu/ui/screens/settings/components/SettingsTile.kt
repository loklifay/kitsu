package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.components.common.KitsuSwitch
import dev.loklifay.kitsu.ui.components.common.SingleChoiceSheet
import dev.loklifay.kitsu.ui.components.common.ValueSlider
import kotlin.math.roundToInt

@Composable
private fun RowScope.TileHeader(
    title: String,
    subtitle: String?,
    icon: ImageVector?,
    enabled: Boolean,
    accentIcon: Boolean = false,
) {
    val alpha = if (enabled) 1f else DISABLED_ALPHA
    if (icon != null) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = (if (accentIcon) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                .copy(alpha = alpha),
        )
        Spacer(modifier = Modifier.width(16.dp))
    }
    Column(modifier = Modifier.weight(1f)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
        )
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
    }
}

@Composable
fun SettingsTile(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    accentIcon: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .settingsSearchTarget(title)
            .then(
                if (onClick != null && enabled) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TileHeader(title, subtitle, icon, enabled, accentIcon)
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun SwitchSettingsTile(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .settingsSearchTarget(title)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = ripple(),
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TileHeader(title, subtitle, icon, enabled)
        Spacer(modifier = Modifier.width(8.dp))
        KitsuSwitch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            interactionSource = interactionSource,
        )
    }
}

/** Commits when the finger lifts, so a drag writes the setting once. */
@Composable
fun SliderSettingsTile(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    steps: Int = 0,
    valueLabel: (Float) -> String = { "${it.roundToInt()}" },
) {
    var sliderValue by remember(value) { mutableFloatStateOf(value) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .settingsSearchTarget(title)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TileHeader(title, subtitle, icon, enabled)
            Text(
                text = valueLabel(sliderValue),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        ValueSlider(
            value = sliderValue,
            onValueChange = { sliderValue = it },
            onValueChangeFinished = { onValueChange(sliderValue) },
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.padding(top = 4.dp),
            colors = SliderDefaults.colors(
                activeTickColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f),
                inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            ),
        )
    }
}

/** A slider over fixed [values]; a stored value between steps shows at the next step up. */
@Composable
fun SteppedSliderSettingsTile(
    title: String,
    values: List<Int>,
    selected: Int,
    onValueChange: (Int) -> Unit,
    valueLabel: @Composable (Int) -> String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val selectedIndex = values.indexOf(selected).takeIf { it >= 0 }
        ?: values.indexOfFirst { it >= selected }.coerceAtLeast(0)
    val labels = values.map { valueLabel(it) }
    val indexAt = { position: Float -> position.roundToInt().coerceIn(0, values.lastIndex) }

    SliderSettingsTile(
        title = title,
        value = selectedIndex.toFloat(),
        onValueChange = { onValueChange(values[indexAt(it)]) },
        valueRange = 0f..values.lastIndex.toFloat(),
        modifier = modifier,
        icon = icon,
        enabled = enabled,
        steps = (values.size - 2).coerceAtLeast(0),
        valueLabel = { labels[indexAt(it)] },
    )
}

@Composable
fun SingleChoiceSettingsTile(
    title: String,
    selectedKey: String,
    options: List<Pair<String, String>>, // key to display label
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    optionIcon: (@Composable (key: String) -> Unit)? = null,
) {
    var showSheet by remember { mutableStateOf(false) }

    val selectedLabel = options.firstOrNull { it.first == selectedKey }?.second ?: selectedKey

    SettingsTile(
        title = title,
        subtitle = subtitle ?: selectedLabel,
        icon = icon,
        enabled = enabled,
        onClick = { showSheet = true },
        modifier = modifier,
    )

    if (showSheet) {
        SingleChoiceSheet(
            title = title,
            options = options,
            selectedKey = selectedKey,
            onSelect = onSelect,
            onDismiss = { showSheet = false },
            optionIcon = optionIcon,
        )
    }
}

private const val DISABLED_ALPHA = 0.38f
