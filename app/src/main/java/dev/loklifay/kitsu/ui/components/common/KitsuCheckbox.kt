package dev.loklifay.kitsu.ui.components.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.ui.theme.currentMotion

private val BOX_SIZE = 20.dp
private val BOX_CORNER = 6.dp
private val BORDER_WIDTH = 2.dp
private val CHECK_SIZE = 14.dp
private const val DISABLED_ALPHA = 0.38f

/** With a null [onCheckedChange] it only draws, and the row around it owns the toggle. */
@Composable
fun KitsuCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
    val motion = currentMotion()
    val scheme = MaterialTheme.colorScheme
    val fill by animateColorAsState(
        targetValue = if (checked) scheme.primary else Color.Transparent,
        animationSpec = motion.spec(spring()),
        label = "checkbox_fill",
    )
    val border by animateColorAsState(
        targetValue = if (checked) scheme.primary else scheme.outline,
        animationSpec = motion.spec(spring()),
        label = "checkbox_border",
    )
    val checkScale by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = motion.spec(spring(), minimal = snap()),
        label = "checkbox_check",
    )

    val toggle = if (onCheckedChange != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                interactionSource = interactionSource ?: remember { MutableInteractionSource() },
                indication = null,
                onValueChange = onCheckedChange,
            )
    } else {
        Modifier
    }

    val shape = RoundedCornerShape(BOX_CORNER)
    Box(
        modifier = modifier
            .then(toggle)
            .size(BOX_SIZE)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(shape)
            .drawBehind { drawRect(fill) }
            .border(BORDER_WIDTH, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checkScale > 0f) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_check),
                contentDescription = null,
                tint = scheme.onPrimary,
                modifier = Modifier
                    .size(CHECK_SIZE)
                    .scale(checkScale),
            )
        }
    }
}
