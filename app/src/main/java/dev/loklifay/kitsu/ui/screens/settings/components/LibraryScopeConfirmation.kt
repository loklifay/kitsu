package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.BackupResult
import dev.loklifay.kitsu.domain.service.SettingsExportService
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.viewmodels.PendingScopeChange

/** The confirmation a `LibraryScopeViewModel` change waits on, and what its backup came to. */
@Composable
fun LibraryScopeConfirmation(
    pending: PendingScopeChange?,
    backupResult: BackupResult?,
    onConfirm: (backupFirst: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onBackupResultShow: () -> Unit,
) {
    val resources = LocalResources.current
    val onBackupResultShown by rememberUpdatedState(onBackupResultShow)

    pending?.let { change ->
        IrreversibleActionDialog(
            title = stringResource(R.string.library_scope_confirm_title),
            message = pluralStringResource(
                R.plurals.library_scope_confirm_message,
                change.tracksLeaving,
                change.tracksLeaving,
            ),
            confirmLabel = stringResource(R.string.action_remove),
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
    }

    LaunchedEffect(backupResult) {
        when (val result = backupResult) {
            is BackupResult.Success ->
                ToastManager.show(resources.getString(R.string.backup_saved, result.location), ToastType.SUCCESS)

            BackupResult.Failure -> ToastManager.show(resources.getString(R.string.backup_failed), ToastType.ERROR)

            BackupResult.TooLarge -> ToastManager.show(
                resources.getString(R.string.backup_too_large, SettingsExportService.MAX_BACKUP_MEGABYTES),
                ToastType.ERROR,
            )

            null -> return@LaunchedEffect
        }
        onBackupResultShown()
    }
}
