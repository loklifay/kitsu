package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/**
 * With no [confirm] the dismiss button spans the width.
 * [dismissOnClickOutside] false protects unsaved input; Back still closes it.
 */
@Composable
fun KitsuDialog(
    onDismiss: () -> Unit,
    title: String?,
    confirm: DialogAction?,
    modifier: Modifier = Modifier,
    dismiss: DialogAction? = DialogAction(stringResource(R.string.action_cancel), onClick = onDismiss),
    icon: ImageVector? = null,
    dismissOnClickOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = dismissOnClickOutside),
    ) {
        Surface(
            shape = DIALOG_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = modifier
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .widthIn(max = MAX_WIDTH)
                .fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp)) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                // Bounded by the window so a long list scrolls inside and the buttons stay visible.
                Column(modifier = Modifier.weight(1f, fill = false), content = content)
                if (confirm != null || dismiss != null) {
                    Spacer(modifier = Modifier.height(24.dp))
                    DialogActionRow(confirm = confirm, dismiss = dismiss)
                }
            }
        }
    }
}

@Composable
fun DialogMessage(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
fun DialogActionRow(confirm: DialogAction?, dismiss: DialogAction?, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        confirm?.let { DialogButton(it, prominent = true, modifier = Modifier.weight(1f)) }
        dismiss?.let { DialogButton(it, prominent = false, modifier = Modifier.weight(1f)) }
    }
}

@Composable
private fun DialogButton(action: DialogAction, prominent: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val colors = when {
        prominent && action.destructive -> ButtonDefaults.buttonColors(
            containerColor = scheme.error,
            contentColor = scheme.onError,
        )

        prominent -> ButtonDefaults.buttonColors()

        else -> ButtonDefaults.buttonColors(
            containerColor = scheme.surfaceContainerHighest,
            contentColor = if (action.destructive) scheme.error else scheme.onSurface,
        )
    }
    Button(
        onClick = action.onClick,
        enabled = action.enabled && !action.busy,
        colors = colors,
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        if (action.busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = LocalContentColor.current,
            )
        } else {
            action.icon?.let { icon ->
                Icon(imageVector = lucide(icon), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(text = action.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val DIALOG_SHAPE = RoundedCornerShape(KitsuRadius.XXXL)
private val MAX_WIDTH = 440.dp
