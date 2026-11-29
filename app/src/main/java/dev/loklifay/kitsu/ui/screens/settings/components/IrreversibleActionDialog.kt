package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuCheckbox
import dev.loklifay.kitsu.ui.components.common.KitsuDialog

/** Confirmation for an irreversible action; the `.ks` backup is ticked by default, a stray file costs less. */
@Composable
fun IrreversibleActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: (backupFirst: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var backupFirst by remember { mutableStateOf(true) }

    KitsuDialog(
        onDismiss = onDismiss,
        title = title,
        confirm = DialogAction(label = confirmLabel, destructive = true, onClick = { onConfirm(backupFirst) }),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            DialogMessage(message)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = backupFirst,
                        role = Role.Checkbox,
                        onValueChange = { backupFirst = it },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KitsuCheckbox(checked = backupFirst, onCheckedChange = null)
                Text(
                    text = stringResource(R.string.backup_offer),
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
    }
}
