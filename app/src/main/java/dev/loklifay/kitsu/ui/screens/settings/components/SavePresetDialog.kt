package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.KitsuTextField

/** Names the curve on screen; a built-in preset's name is refused because the picker shows both lists together. */
@Composable
fun SavePresetDialog(
    initialName: String,
    isNameAllowed: (String) -> Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    val allowed = isNameAllowed(name)

    val nameTaken = name.isNotBlank() && !allowed

    KitsuDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.eq_preset_save),
        confirm = DialogAction(
            label = stringResource(R.string.action_save),
            enabled = allowed,
            onClick = { onConfirm(name) },
        ),
    ) {
        KitsuTextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.eq_preset_save_name),
            isError = nameTaken,
            supportingText = if (nameTaken) stringResource(R.string.eq_preset_name_taken) else null,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
