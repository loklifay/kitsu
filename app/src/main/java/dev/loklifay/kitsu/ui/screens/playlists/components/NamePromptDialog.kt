package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.lucide

/** Single-field prompt used for duplicating a playlist and for quick creation inside sheets. */
@Composable
fun NamePromptDialog(
    title: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    initialValue: String = "",
    label: String = stringResource(R.string.playlist_name),
    @DrawableRes icon: Int = Lucide.drawable.lucide_ic_list_music,
) {
    var value by remember { mutableStateOf(initialValue) }
    val confirm = { if (value.isNotBlank()) onConfirm(value.trim()) }

    KitsuDialog(
        onDismiss = onDismiss,
        title = title,
        icon = lucide(icon),
        dismissOnClickOutside = false,
        confirm = DialogAction(
            label = confirmText,
            enabled = value.isNotBlank(),
            onClick = confirm,
        ),
    ) {
        val focusRequester = remember { FocusRequester() }
        KitsuTextField(
            value = value,
            onValueChange = { value = it },
            label = label,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { confirm() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
        )
        // Inside the dialog's own composition: the field is attached by the time this runs.
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
}
