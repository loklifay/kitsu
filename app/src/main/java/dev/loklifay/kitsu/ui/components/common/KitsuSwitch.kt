package dev.loklifay.kitsu.ui.components.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.theme.currentMotion

private val TRACK_WIDTH = 40.dp
private val TRACK_HEIGHT = 24.dp
private val THUMB_SIZE = 18.dp
private val THUMB_PRESSED_WIDTH = 24.dp
private val THUMB_SHADOW = Color.Black.copy(alpha = 0.18f)
private const val DISABLED_ALPHA = 0.38f

/**
 * With a null [onCheckedChange] it only draws and the row owns the toggle;
 * pass the row's [interactionSource] to show the press.
 */
@Composable
fun KitsuSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val motion = currentMotion()
    val position by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = motion.spec(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), minimal = snap()),
        label = "switch_position",
    )
    val stretch by animateFloatAsState(
        targetValue = if (pressed && enabled && motion.decorates) 1f else 0f,
        animationSpec = motion.spec(spring(stiffness = Spring.StiffnessMedium), minimal = snap()),
        label = "switch_stretch",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        label = "switch_track",
    )
    // On a white accent a white thumb vanishes; onPrimary guarantees contrast.
    val thumbColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.onPrimary else Color.White,
        label = "switch_thumb",
    )

    val toggle = if (onCheckedChange != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactions,
                indication = null,
                onValueChange = onCheckedChange,
            )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(toggle)
            .size(TRACK_WIDTH, TRACK_HEIGHT)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .drawBehind {
                drawRoundRect(color = trackColor, cornerRadius = CornerRadius(size.height / 2))
                val inset = (size.height - THUMB_SIZE.toPx()) / 2
                val thumbHeight = THUMB_SIZE.toPx()
                val thumbWidth = thumbHeight + (THUMB_PRESSED_WIDTH.toPx() - thumbHeight) * stretch
                val travel = size.width - inset * 2 - thumbWidth
                val topLeft = Offset(inset + travel * position, inset)
                val corner = CornerRadius(thumbHeight / 2)
                drawRoundRect(
                    color = THUMB_SHADOW,
                    topLeft = topLeft + Offset(0f, 1.dp.toPx()),
                    size = Size(thumbWidth, thumbHeight),
                    cornerRadius = corner,
                )
                drawRoundRect(
                    color = thumbColor,
                    topLeft = topLeft,
                    size = Size(thumbWidth, thumbHeight),
                    cornerRadius = corner,
                )
            },
    )
}
