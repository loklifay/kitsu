package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion
import kotlin.math.roundToInt

private val SLOT_WIDTH = 48.dp
private val SLOT_HEIGHT = 40.dp
private val PILL_INSET = 4.dp
private const val FULL_TURN = 360f
private val IMAGE_SIZE = 28.dp
private val IMAGE_CORNER = KitsuRadius.S
private const val SELECTED_SCALE = 1.12f

/** Options as a row of icons with a sliding selection; [onSelect] gets the tapped icon's window position. */
@Composable
fun IconPillTile(
    title: String,
    selectedKey: String,
    options: List<IconPillOption>,
    onSelect: (key: String, origin: Offset?) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val selectedIndex = options.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    // Written from layout and read only by the tap, so nothing recomposes on it.
    val centres = remember { HashMap<String, Offset>() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .settingsSearchTarget(title)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(16.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            AnimatedContent(
                targetState = options[selectedIndex].label,
                transitionSpec = {
                    (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
                },
                label = "pill_label",
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))

        val indicator by animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec = currentMotion().spec(
                spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                minimal = snap(),
            ),
            label = "pill_indicator",
        )
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(PILL_INSET),
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset((SLOT_WIDTH.toPx() * indicator).roundToInt(), 0) }
                    .size(SLOT_WIDTH, SLOT_HEIGHT)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Row(modifier = Modifier.selectableGroup()) {
                options.forEach { option ->
                    PillSlot(
                        option = option,
                        selected = option.key == selectedKey,
                        onClick = { onSelect(option.key, centres[option.key]) },
                        modifier = Modifier.onGloballyPositioned { centres[option.key] = it.boundsInWindow().center },
                    )
                }
            }
        }
    }
}

@Composable
private fun PillSlot(option: IconPillOption, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tint by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "pill_tint",
    )
    // A full turn into the selection, and back out of it; the scale gives the landing a small bounce.
    val turn by animateFloatAsState(
        targetValue = if (selected) FULL_TURN else 0f,
        animationSpec = currentMotion().spec(
            spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow),
            minimal = snap(),
        ),
        label = "pill_turn",
    )
    val scale by animateFloatAsState(
        targetValue = if (selected) SELECTED_SCALE else 1f,
        animationSpec = currentMotion().spec(spring(dampingRatio = Spring.DampingRatioMediumBouncy), minimal = snap()),
        label = "pill_scale",
    )
    Box(
        modifier = modifier
            .size(SLOT_WIDTH, SLOT_HEIGHT)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = option.label },
        contentAlignment = Alignment.Center,
    ) {
        if (option.tinted) {
            Icon(
                imageVector = lucide(option.icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        rotationZ = turn
                        scaleX = scale
                        scaleY = scale
                    },
            )
        } else {
            Image(
                painter = painterResource(option.icon),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(IMAGE_SIZE)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(IMAGE_CORNER)),
            )
        }
    }
}
