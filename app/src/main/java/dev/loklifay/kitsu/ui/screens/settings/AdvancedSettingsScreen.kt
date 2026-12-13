package dev.loklifay.kitsu.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.BuildConfig
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.domain.service.AppDataOperation
import dev.loklifay.kitsu.domain.service.BackupResult
import dev.loklifay.kitsu.domain.service.ExportResult
import dev.loklifay.kitsu.domain.service.ImportResult
import dev.loklifay.kitsu.domain.service.SettingsExportService
import dev.loklifay.kitsu.ui.components.common.FactPill
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.screens.settings.components.IrreversibleActionDialog
import dev.loklifay.kitsu.ui.screens.settings.components.NestedSettings
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.settingsSearchTarget
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.AppDataViewModel
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import java.time.LocalDate

val ADVANCED_SETTINGS = settingsIndex(
    SettingsTarget.ADVANCED,
    R.string.advanced_view_logs to "logging debug log",
    R.string.advanced_dev_mode to "developer mode",
    R.string.advanced_clear_cache to "clear cache clean",
    R.string.advanced_reset to "reset settings default",
    R.string.advanced_export to "export settings backup ks",
    R.string.advanced_import to "import settings restore backup ks",
    R.string.advanced_clear_data to "clear data wipe library",
)

@Composable
fun AdvancedSettingsScreen(
    onNavigateBack: () -> Unit = {},
    onNavigateToErrorLogs: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    dataViewModel: AppDataViewModel = hiltViewModel(),
) {
    val advanced by viewModel.advancedPreferences.collectAsStateWithLifecycle()
    val importResult by dataViewModel.importResult.collectAsStateWithLifecycle()
    val backupResult by dataViewModel.backupResult.collectAsStateWithLifecycle()
    val exportResult by dataViewModel.exportResult.collectAsStateWithLifecycle()
    val cacheCleared by dataViewModel.cacheCleared.collectAsStateWithLifecycle()
    val logCount by dataViewModel.logCount.collectAsStateWithLifecycle()
    val busy by dataViewModel.busy.collectAsStateWithLifecycle()
    var showResetDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    // Held as a Uri: the confirmation below outlives the picker.
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    val context = LocalContext.current
    val resources = LocalResources.current

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(SettingsExportService.MIME_TYPE),
    ) { uri ->
        if (uri != null) dataViewModel.exportSettings { context.contentResolver.openOutputStream(uri) }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> pendingImport = uri }

    LaunchedEffect(importResult) {
        when (val result = importResult) {
            is ImportResult.Success -> {
                // A short playlist needs its explanation with it: the tracks the backup named are
                // not in this library, and only the count can say so.
                val message = if (result.tracksMissing > 0) {
                    resources.getString(
                        R.string.import_success_partial,
                        result.prefsRestored,
                        result.playlistsRestored,
                        result.tracksRestored,
                        result.tracksMissing,
                    )
                } else {
                    resources.getString(
                        R.string.import_success,
                        result.prefsRestored,
                        result.playlistsRestored,
                        result.tracksRestored,
                    )
                }
                val state = result.libraryState
                val restoredAnything =
                    state.favourites + state.listens + state.bookmarks + state.profiles + state.queues > 0
                val full = if (restoredAnything) {
                    message + LINE_BREAK + resources.getString(
                        R.string.import_success_state,
                        state.favourites,
                        state.listens,
                        state.bookmarks,
                        state.profiles,
                        state.queues,
                    )
                } else {
                    message
                }
                val warnings = listOfNotNull(
                    when {
                        result.settingsFailed -> resources.getString(R.string.import_settings_failed)
                        result.scanScopeKept -> resources.getString(R.string.import_scope_kept)
                        else -> null
                    },
                    result.coversFailed.takeIf { it > 0 }
                        ?.let { resources.getString(R.string.import_covers_failed, it) },
                )
                ToastManager.show(
                    (listOf(full) + warnings).joinToString(LINE_BREAK),
                    if (warnings.isEmpty()) ToastType.SUCCESS else ToastType.WARNING,
                )
                dataViewModel.clearImportResult()
            }

            is ImportResult.Error -> {
                ToastManager.show(resources.getString(R.string.import_failed), ToastType.ERROR)
                dataViewModel.clearImportResult()
            }

            null -> {}
        }
    }

    LaunchedEffect(exportResult) {
        when (exportResult) {
            ExportResult.WRITTEN ->
                ToastManager.show(resources.getString(R.string.export_success), ToastType.SUCCESS)

            ExportResult.TOO_LARGE -> ToastManager.show(
                resources.getString(R.string.export_too_large, SettingsExportService.MAX_BACKUP_MEGABYTES),
                ToastType.ERROR,
            )

            ExportResult.FAILED ->
                ToastManager.show(resources.getString(R.string.export_failed), ToastType.ERROR)

            null -> return@LaunchedEffect
        }
        dataViewModel.clearExportResult()
    }

    LaunchedEffect(backupResult) {
        when (val result = backupResult) {
            is BackupResult.Success -> {
                ToastManager.show(
                    resources.getString(R.string.backup_saved, result.location),
                    ToastType.SUCCESS,
                )
                dataViewModel.clearBackupResult()
            }

            BackupResult.Failure -> {
                ToastManager.show(resources.getString(R.string.backup_failed), ToastType.ERROR)
                dataViewModel.clearBackupResult()
            }

            BackupResult.TooLarge -> {
                ToastManager.show(
                    resources.getString(R.string.backup_too_large, SettingsExportService.MAX_BACKUP_MEGABYTES),
                    ToastType.ERROR,
                )
                dataViewModel.clearBackupResult()
            }

            null -> {}
        }
    }

    LaunchedEffect(cacheCleared) {
        if (!cacheCleared) return@LaunchedEffect
        context.showToast(R.string.advanced_clear_cache_done, ToastType.SUCCESS)
        dataViewModel.clearCacheResult()
    }

    val engines = dataViewModel.audioEngineNames
    val developerFacts = listOf(
        DeveloperFact(
            title = stringResource(R.string.advanced_dev_version),
            value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            icon = Lucide.drawable.lucide_ic_tag,
        ),
        DeveloperFact(
            title = stringResource(R.string.advanced_dev_build),
            value = if (BuildConfig.DEBUG) "debug" else "release",
            icon = Lucide.drawable.lucide_ic_hammer,
        ),
        DeveloperFact(
            title = stringResource(R.string.advanced_dev_device),
            value = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} " +
                "(API ${Build.VERSION.SDK_INT})",
            icon = Lucide.drawable.lucide_ic_smartphone,
        ),
        DeveloperFact(
            title = stringResource(R.string.advanced_dev_effects),
            value = when {
                engines == null -> stringResource(R.string.advanced_dev_effects_unknown)
                engines.isEmpty() -> stringResource(R.string.advanced_dev_effects_none)
                else -> engines.joinToString(", ")
            },
            icon = Lucide.drawable.lucide_ic_audio_lines,
        ),
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_advanced),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.ADVANCED,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.advanced_maintenance)) {
                SettingsTile(
                    title = stringResource(R.string.advanced_view_logs),
                    icon = lucide(Lucide.drawable.lucide_ic_scroll_text),
                    subtitle = stringResource(R.string.advanced_view_logs_desc),
                    onClick = onNavigateToErrorLogs,
                    trailing = if (logCount > 0) {
                        { FactPill(pluralStringResource(R.plurals.logs_entries, logCount, logCount)) }
                    } else {
                        null
                    },
                )

                SettingsTile(
                    title = stringResource(R.string.advanced_clear_cache),
                    icon = lucide(Lucide.drawable.lucide_ic_brush_cleaning),
                    subtitle = stringResource(R.string.advanced_clear_cache_desc),
                    onClick = { dataViewModel.clearCache() },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.advanced_backup)) {
                val exporting = busy == AppDataOperation.Export
                SettingsTile(
                    title = stringResource(R.string.advanced_export),
                    icon = lucide(Lucide.drawable.lucide_ic_file_up),
                    subtitle = stringResource(
                        if (exporting) R.string.advanced_export_running else R.string.advanced_export_desc,
                    ),
                    enabled = busy == null || exporting,
                    onClick = { exportLauncher.launch("kitsu_${LocalDate.now()}.ks") }.takeIf { busy == null },
                    trailing = if (exporting) {
                        { CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp) }
                    } else {
                        null
                    },
                )

                // Red like the danger zone: an import replaces the library state it restores into.
                DangerRow(
                    title = stringResource(R.string.advanced_import),
                    subtitle = stringResource(R.string.advanced_import_desc),
                    icon = Lucide.drawable.lucide_ic_file_down,
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    busy = busy,
                    operation = AppDataOperation.Import,
                    runningText = R.string.advanced_import_running,
                )

                SectionNote(
                    text = stringResource(R.string.advanced_backup_note),
                    icon = Lucide.drawable.lucide_ic_folder_archive,
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.advanced_development)) {
                SwitchSettingsTile(
                    title = stringResource(R.string.advanced_dev_mode),
                    icon = lucide(Lucide.drawable.lucide_ic_code),
                    subtitle = stringResource(
                        if (advanced.developerMode) R.string.advanced_dev_desc_on else R.string.advanced_dev_desc,
                    ),
                    checked = advanced.developerMode,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.DEVELOPER_MODE, it)
                    },
                )

                NestedSettings(visible = advanced.developerMode) {
                    DeveloperInfoCard(
                        title = stringResource(R.string.advanced_dev_info),
                        facts = developerFacts,
                        onCopy = { text -> context.copyToClipboard(text) },
                    )
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.advanced_data)) {
                DangerZone(note = stringResource(R.string.advanced_danger_note)) {
                    DangerRow(
                        title = stringResource(R.string.advanced_reset),
                        subtitle = stringResource(R.string.advanced_reset_desc),
                        icon = Lucide.drawable.lucide_ic_rotate_ccw,
                        onClick = { showResetDialog = true },
                        busy = busy,
                        operation = AppDataOperation.ResetPreferences,
                        runningText = R.string.advanced_reset_running,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = DANGER_DIVIDER_ALPHA),
                    )
                    DangerRow(
                        title = stringResource(R.string.advanced_clear_data),
                        subtitle = stringResource(R.string.advanced_clear_data_desc),
                        icon = Lucide.drawable.lucide_ic_trash_2,
                        onClick = { showClearDataDialog = true },
                        busy = busy,
                        operation = AppDataOperation.ResetAll,
                        runningText = R.string.advanced_clear_data_running,
                    )
                }
            }
        }
    }

    if (showResetDialog) {
        IrreversibleActionDialog(
            title = stringResource(R.string.advanced_reset_title),
            message = stringResource(R.string.advanced_reset_message),
            confirmLabel = stringResource(R.string.action_reset),
            onConfirm = { backupFirst ->
                dataViewModel.clearAllPreferences(backupFirst)
                showResetDialog = false
            },
            onDismiss = { showResetDialog = false },
        )
    }

    if (showClearDataDialog) {
        IrreversibleActionDialog(
            title = stringResource(R.string.advanced_clear_title),
            message = stringResource(R.string.advanced_clear_message),
            confirmLabel = stringResource(R.string.action_clear),
            onConfirm = { backupFirst ->
                dataViewModel.clearAllData(backupFirst)
                showClearDataDialog = false
            },
            onDismiss = { showClearDataDialog = false },
        )
    }

    pendingImport?.let { uri ->
        IrreversibleActionDialog(
            title = stringResource(R.string.advanced_import_title),
            message = stringResource(R.string.advanced_import_message),
            confirmLabel = stringResource(R.string.action_import),
            onConfirm = { backupFirst ->
                dataViewModel.importSettings({ context.contentResolver.openInputStream(uri) }, backupFirst)
                pendingImport = null
            },
            onDismiss = { pendingImport = null },
        )
    }
}

private data class DeveloperFact(val title: String, val value: String, @DrawableRes val icon: Int)

/** The facts a bug report asks for; a row copies its value, the header button all of them. */
@Composable
private fun DeveloperInfoCard(title: String, facts: List<DeveloperFact>, onCopy: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XL),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
    ) {
        Column(modifier = Modifier.padding(bottom = 8.dp)) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onCopy(facts.joinToString(LINE_BREAK) { "${it.title}: ${it.value}" }) }) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_copy),
                        contentDescription = stringResource(R.string.action_copy),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            facts.forEach { fact ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsSearchTarget(fact.title)
                        .clickable(role = Role.Button) { onCopy(fact.value) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = lucide(fact.icon),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fact.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = fact.value,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Actions that cannot be undone, fenced off in the error colour so none is tapped in passing. */
@Composable
private fun DangerZone(note: String, content: @Composable ColumnScope.() -> Unit) {
    val error = MaterialTheme.colorScheme.error
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XXL),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = DANGER_TINT_ALPHA),
        border = BorderStroke(1.dp, error.copy(alpha = DANGER_BORDER_ALPHA)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_triangle_alert),
                    contentDescription = null,
                    tint = error,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

/** While [busy] is set, the row of that operation shows its progress and the others wait, dimmed. */
@Composable
private fun DangerRow(
    title: String,
    subtitle: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    busy: AppDataOperation? = null,
    operation: AppDataOperation? = null,
    @StringRes runningText: Int? = null,
) {
    val error = MaterialTheme.colorScheme.error
    val running = busy != null && busy == operation
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchTarget(title)
            .clickable(enabled = busy == null, role = Role.Button, onClick = onClick)
            .alpha(if (busy == null || running) 1f else DISABLED_ALPHA)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(error.copy(alpha = DANGER_BADGE_ALPHA)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = lucide(icon),
                contentDescription = null,
                tint = error,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = error)
            Text(
                text = if (running && runningText != null) stringResource(runningText) else subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (running) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = error, strokeWidth = 2.dp)
        } else {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_chevron_right),
                contentDescription = null,
                tint = error.copy(alpha = DANGER_BORDER_ALPHA),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SectionNote(text: String, @DrawableRes icon: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
    ) {
        Icon(
            imageVector = lucide(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(16.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun Context.copyToClipboard(text: String) {
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(text, text))
    showToast(R.string.file_info_copied, ToastType.SUCCESS)
}

/** The import summary is two sentences, and a toast is the only place they both fit. */
private const val LINE_BREAK = "\n"
private const val DANGER_TINT_ALPHA = 0.35f
private const val DANGER_BORDER_ALPHA = 0.4f
private const val DANGER_BADGE_ALPHA = 0.12f
private const val DANGER_DIVIDER_ALPHA = 0.15f
private const val DISABLED_ALPHA = 0.38f
