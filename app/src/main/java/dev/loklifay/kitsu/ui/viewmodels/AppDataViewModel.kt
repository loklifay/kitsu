package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.service.AppDataOperation
import dev.loklifay.kitsu.domain.service.AppDataOperations
import dev.loklifay.kitsu.domain.service.AppDataReset
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.BackupResult
import dev.loklifay.kitsu.domain.service.ErrorLoggingService
import dev.loklifay.kitsu.domain.service.ExportResult
import dev.loklifay.kitsu.domain.service.ImportResult
import dev.loklifay.kitsu.domain.service.LocalBackupService
import dev.loklifay.kitsu.domain.service.SettingsExportService
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import dev.loklifay.kitsu.service.ExternalMediaResolver
import dev.loklifay.kitsu.util.userFile
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The destructive end of the settings: wiping caches, preferences and data, and backing them up,
 * plus the device facts the developer section reports.
 */
@HiltViewModel
class AppDataViewModel @Inject constructor(
    private val waveformCacheService: WaveformCacheService,
    private val externalMediaResolver: ExternalMediaResolver,
    private val errorLoggingService: ErrorLoggingService,
    private val settingsExportService: SettingsExportService,
    private val localBackupService: LocalBackupService,
    private val appDataReset: AppDataReset,
    private val appDataOperations: AppDataOperations,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
    audioEffectsService: AudioEffectsService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    /** How the platform names its audio engines, or null when it refuses to list them at all. */
    val audioEngineNames: List<String>? = audioEffectsService.platformEngineNames

    val logCount: StateFlow<Int> = errorLoggingService.getLogCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    private val _cacheCleared = MutableStateFlow(false)
    val cacheCleared: StateFlow<Boolean> = _cacheCleared.asStateFlow()

    private val _importResult = MutableStateFlow<ImportResult?>(null)
    val importResult: StateFlow<ImportResult?> = _importResult.asStateFlow()

    private val _exportResult = MutableStateFlow<ExportResult?>(null)
    val exportResult: StateFlow<ExportResult?> = _exportResult.asStateFlow()

    private val _backupResult = MutableStateFlow<BackupResult?>(null)
    val backupResult: StateFlow<BackupResult?> = _backupResult.asStateFlow()

    /** The export, import or reset under way; the screen holds the others back until it ends. */
    val busy: StateFlow<AppDataOperation?> = appDataOperations.busy

    /** The caches only: stored covers are library data the rows point at, not a cache. */
    fun clearCache() {
        viewModelScope.launch(ioDispatcher) {
            waveformCacheService.clearCache()
            externalMediaResolver.clearCache()
            _cacheCleared.value = true
        }
    }

    fun clearCacheResult() {
        _cacheCleared.value = false
    }

    fun clearAllPreferences(backupFirst: Boolean) {
        launchOperation(AppDataOperation.ResetPreferences, backupFirst) { appDataReset.resetPreferences() }
    }

    /** Full reset; see [AppDataReset]. */
    fun clearAllData(backupFirst: Boolean) {
        launchOperation(AppDataOperation.ResetAll, backupFirst) { appDataReset.resetAll() }
    }

    /**
     * Opens and closes the stream inside the operation, so a concurrent reset waits for the whole file.
     * A null stream is a failed export.
     */
    fun exportSettings(openStream: () -> OutputStream?) {
        launchOperation(AppDataOperation.Export, backupFirst = false) {
            _exportResult.value = userFile(TAG, "Settings export", ioDispatcher) {
                openStream()?.use { settingsExportService.exportToStream(it) }
            } ?: ExportResult.FAILED
        }
    }

    fun clearExportResult() {
        _exportResult.value = null
    }

    /** Restoring overwrites every preference the file names, so a backup is offered first. */
    fun importSettings(openStream: () -> InputStream?, backupFirst: Boolean) {
        launchOperation(AppDataOperation.Import, backupFirst) {
            _importResult.value = userFile(TAG, "Settings import", ioDispatcher) {
                openStream()?.use { settingsExportService.importFromStream(it) }
            } ?: ImportResult.Error
        }
    }

    fun clearImportResult() {
        _importResult.value = null
    }

    fun clearBackupResult() {
        _backupResult.value = null
    }

    /**
     * On the application scope, so leaving the screen cannot stop it halfway; the backup is the operation's
     * first step, and a failed one leaves everything as it was.
     */
    private fun launchOperation(operation: AppDataOperation, backupFirst: Boolean, block: suspend () -> Unit) {
        applicationScope.launch(ioDispatcher) {
            appDataOperations.run(operation) { if (backedUp(backupFirst)) block() }
        }
    }

    /**
     * False when a backup was requested and failed; the caller then changes nothing.
     */
    private suspend fun backedUp(requested: Boolean): Boolean {
        if (!requested) return true
        val result = localBackupService.writeBackup()
        _backupResult.value = result
        return result is BackupResult.Success
    }
}

private const val STOP_TIMEOUT_MS = 5_000L
private const val TAG = "AppData"
