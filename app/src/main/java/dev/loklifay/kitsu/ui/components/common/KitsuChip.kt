package dev.loklifay.kitsu.ui.components.common

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.theme.currentMotion

/**
 * Drawn by hand because a Material3 chip swallows the gesture a long press needs.
 * [onRemove] adds a trailing "×"; [role] is a checkbox for a toggle, a radio for a single choice.
 */
@Composable
fun KitsuChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    onRemove: (() -> Unit)? = null,
    enabled: Boolean = true,
    role: Role = Role.Checkbox,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = currentMotion()
    val container by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.surfaceContainerHigh,
        animationSpec = motion.spec(spring()),
        label = "chip_container",
    )
    val content by animateColorAsState(
        targetValue = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
        animationSpec = motion.spec(spring()),
        label = "chip_content",
    )
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(CHIP_HEIGHT)
            .clip(CircleShape)
            .background(container)
            .combinedClickable(
                enabled = enabled,
                role = role,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(start = if (icon != null) 10.dp else 14.dp, end = if (onRemove != null) 4.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(imageVector = lucide(icon), contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onRemove != null) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(REMOVE_SIZE)
                    .clip(CircleShape)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_x),
                    contentDescription = stringResource(R.string.chip_remove, label),
                    tint = content,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

private val CHIP_HEIGHT = 36.dp
private val REMOVE_SIZE = 28.dp
private const val DISABLED_ALPHA = 0.38f
