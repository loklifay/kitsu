package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.components.common.RulerPicker

/** A whole-number setting picked on a [RulerPicker] in the open; the chosen value stands large on the right. */
@Composable
fun RulerSettingsTile(
    title: String,
    range: IntRange,
    value: Int,
    onValueChange: (Int) -> Unit,
    valueText: (Int) -> String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    majorEvery: Int = 5,
    tickLabel: (Int) -> String = Int::toString,
    onTick: () -> Unit = {},
) {
    // What the tape shows while it rolls; the setting itself is written when it settles.
    var rolling by remember(value) { mutableIntStateOf(value) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .settingsSearchTarget(title)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(16.dp))
            }
            Text(text = title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            AnimatedContent(
                targetState = rolling,
                transitionSpec = {
                    val up = targetState > initialState
                    (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith
                        (slideOutVertically { if (up) -it else it } + fadeOut())
                },
                label = "ruler_value",
            ) { shown ->
                Text(
                    text = valueText(shown),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        RulerPicker(
            range = range,
            value = value,
            onValueChange = onValueChange,
            label = title,
            majorEvery = majorEvery,
            valueText = tickLabel,
            onTick = onTick,
            onRoll = { rolling = it },
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
