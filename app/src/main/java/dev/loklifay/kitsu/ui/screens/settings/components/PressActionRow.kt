package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.components.common.SingleChoiceSheet
import dev.loklifay.kitsu.ui.components.common.lucide

/**
 * One press or gesture and what it does: how it is made on the left, the action's glyph on the right.
 * A tap opens the [choices] with their glyphs; without choices the row only shows a fixed action.
 */
@Composable
fun PressActionRow(
    title: String,
    glyph: PressGlyph,
    action: PressAction,
    shape: Shape,
    container: Color,
    modifier: Modifier = Modifier,
    choices: List<PressAction> = emptyList(),
    onSelect: (key: String) -> Unit = {},
    sheetSubtitle: String? = null,
) {
    var picking by remember { mutableStateOf(false) }
    val interactive = choices.isNotEmpty()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .settingsSearchTarget(title)
            .then(if (interactive) Modifier.clickable(role = Role.Button) { picking = true } else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PressGlyphBadge(glyph = glyph, active = action != PressAction.NONE)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            AnimatedContent(
                targetState = action,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "press_action_label",
            ) { shown ->
                Text(
                    text = stringResource(shown.label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        ActionGlyph(action = action, fixed = !interactive)
    }

    if (picking) {
        SingleChoiceSheet(
            title = title,
            subtitle = sheetSubtitle,
            options = choices.map { it.key to stringResource(it.label) },
            selectedKey = action.key,
            onSelect = onSelect,
            onDismiss = { picking = false },
            optionIcon = { key ->
                Icon(
                    imageVector = lucide(PressAction.of(key).icon),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            },
        )
    }
}

@Composable
private fun ActionGlyph(action: PressAction, fixed: Boolean) {
    val idle = action == PressAction.NONE || fixed
    val container by animateColorAsState(
        if (idle) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.secondaryContainer,
        label = "press_action_container",
    )
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = action,
            transitionSpec = {
                scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn() togetherWith fadeOut()
            },
            label = "press_action_glyph",
        ) { shown ->
            Icon(
                imageVector = lucide(shown.icon),
                contentDescription = null,
                tint = if (idle) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
