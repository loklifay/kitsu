package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.currentMotion

/**
 * A section title with a preview switch beside it. As a sticky header it keeps the preview
 * pinned over the section's settings while they scroll.
 */
@Composable
fun PreviewSectionHeader(
    title: String,
    toggleLabel: String,
    shown: Boolean,
    onShownChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            PreviewToggle(label = toggleLabel, shown = shown, onShownChange = onShownChange)
        }
        AnimatedVisibility(
            visible = shown,
            enter = currentMotion().enter(expandVertically(tween(ANIM_MS)) + fadeIn(tween(ANIM_MS))),
            exit = currentMotion().exit(shrinkVertically(tween(ANIM_MS)) + fadeOut(tween(ANIM_MS))),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) { preview() }
        }
        Spacer(modifier = Modifier.size(4.dp))
    }
}

@Composable
private fun PreviewToggle(label: String, shown: Boolean, onShownChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (shown) scheme.primaryContainer else scheme.surfaceContainerHigh,
        label = "preview_toggle",
    )
    val content = if (shown) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .toggleable(value = shown, role = Role.Switch, onValueChange = onShownChange)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(if (shown) Lucide.drawable.lucide_ic_eye else Lucide.drawable.lucide_ic_eye_off),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = content)
    }
}

private const val ANIM_MS = 220
