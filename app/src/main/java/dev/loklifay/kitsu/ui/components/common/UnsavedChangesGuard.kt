package dev.loklifay.kitsu.ui.components.common

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import dev.loklifay.kitsu.R

/**
 * Asks when [hasChanges] and the editor is left by Back or the returned callback.
 * "Save?" with [onSave], else "discard?".
 */
@Composable
fun rememberUnsavedChangesGuard(hasChanges: Boolean, onLeave: () -> Unit, onSave: (() -> Unit)? = null): () -> Unit {
    var asking by remember { mutableStateOf(false) }
    val changed by rememberUpdatedState(hasChanges)
    val leave by rememberUpdatedState(onLeave)

    BackHandler(enabled = hasChanges) { asking = true }

    if (asking) {
        val close = { asking = false }
        KitsuDialog(
            onDismiss = close,
            title = stringResource(if (onSave != null) R.string.unsaved_title_save else R.string.unsaved_title_discard),
            confirm = if (onSave != null) {
                DialogAction(stringResource(R.string.action_save)) {
                    close()
                    onSave()
                }
            } else {
                DialogAction(stringResource(R.string.action_discard), destructive = true) {
                    close()
                    onLeave()
                }
            },
            dismiss = if (onSave != null) {
                DialogAction(stringResource(R.string.action_discard), destructive = true) {
                    close()
                    onLeave()
                }
            } else {
                DialogAction(stringResource(R.string.action_cancel), onClick = close)
            },
        ) {
            DialogMessage(stringResource(R.string.unsaved_message))
        }
    }

    return remember { { if (changed) asking = true else leave() } }
}
