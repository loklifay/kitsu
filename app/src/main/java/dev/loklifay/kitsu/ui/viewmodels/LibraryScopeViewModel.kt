package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.scanner.LibraryScopeLock
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.DurationBands
import dev.loklifay.kitsu.domain.model.DurationScale
import dev.loklifay.kitsu.domain.service.BackupResult
import dev.loklifay.kitsu.domain.service.LibraryScopeImpact
import dev.loklifay.kitsu.domain.service.LocalBackupService
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.util.AppLanguage
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** An edit to the settings that decide which files the library holds. */
sealed interface ScopeChange {
    fun applyTo(scanner: ScannerPreferences): ScannerPreferences

    data class Mode(val mode: String) : ScopeChange {
        override fun applyTo(scanner: ScannerPreferences) = scanner.copy(scanMode = mode)
    }

    data class Folders(val included: List<String>, val excluded: List<String>) : ScopeChange {
        override fun applyTo(scanner: ScannerPreferences) =
            scanner.copy(scanFolders = included, excludedFolders = excluded)
    }

    data class Excluded(val excluded: List<String>) : ScopeChange {
        override fun applyTo(scanner: ScannerPreferences) = scanner.copy(excludedFolders = excluded)
    }

    /** The folder list's own "exclude" action: the same exclusion the settings keep. */
    data class ExcludeFolder(val path: String) : ScopeChange {
        override fun applyTo(scanner: ScannerPreferences) = scanner.copy(
            excludedFolders = (scanner.excludedFolders + path).distinct(),
        )
    }

    data class ScanHidden(val enabled: Boolean) : ScopeChange {
        override fun applyTo(scanner: ScannerPreferences) = scanner.copy(scanHiddenFolders = enabled)
    }

    /** [minSeconds] and [maxMinutes] as the settings store them; 0 is no limit. */
    data class Duration(val minSeconds: Int, val maxMinutes: Int) : ScopeChange {
        override fun applyTo(scanner: ScannerPreferences) =
            scanner.copy(minTrackDuration = minSeconds, maxTrackDuration = maxMinutes)
    }

    /**
     * Toggling cue sheets changes which rows a file makes: the image's own, or one per sheet track.
     * The other kind of rows goes, with its plays and playlist places; only a full scan re-cuts.
     */
    data class CueSheets(val enabled: Boolean) : ScopeChange {
        override fun applyTo(scanner: ScannerPreferences) = scanner.copy(readCueSheets = enabled)
    }

    data class HiddenPatterns(val patterns: List<String>) : ScopeChange {
        override fun applyTo(scanner: ScannerPreferences) =
            scanner.copy(hiddenFolderPatterns = patterns.filter { it.isNotBlank() }.distinct())
    }
}

/** A change that would remove [leaving] from the library, held until the user confirms it. */
data class PendingScopeChange(val change: ScopeChange, val leaving: Set<Long>) {
    val tracksLeaving: Int get() = leaving.size
}

/**
 * Applies changes to the library's scope. Dropping a track cascades its plays, playlist places and bookmarks,
 * so such a change is confirmed with a backup offer; a scan follows either way.
 */
@HiltViewModel
class LibraryScopeViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val trackDao: TrackDao,
    private val folderDao: FolderDao,
    private val localBackupService: LocalBackupService,
    private val scopeImpact: LibraryScopeImpact,
    private val scopeLock: LibraryScopeLock,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val scopeEdits = Mutex()

    private val _pending = MutableStateFlow<PendingScopeChange?>(null)
    val pending: StateFlow<PendingScopeChange?> = _pending.asStateFlow()

    private val _refusals = MutableStateFlow(0)

    /** Grows with every proposal not applied, so its control returns to the stored value. */
    val refusals: StateFlow<Int> = _refusals.asStateFlow()

    private val _backupResult = MutableStateFlow<BackupResult?>(null)
    val backupResult: StateFlow<BackupResult?> = _backupResult.asStateFlow()

    private val _libraryFolders = MutableStateFlow<List<String>>(emptyList())

    /** Every folder the library has held tracks in, for previewing what a hidden-folder rule would take. */
    val libraryFolders: StateFlow<List<String>> = _libraryFolders.asStateFlow()

    /** Counts hidden rows too, as [LibraryScopeImpact] does. */
    val durationBands: StateFlow<DurationBands> = trackDao.getDurationBuckets(DURATION_BUCKET_SEC * MILLIS_PER_SECOND)
        .map { buckets -> DurationScale.histogram(buckets, DURATION_BUCKET_SEC) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DurationBands())

    /** Visible tracks only, unlike [durationBands]. */
    val trackCount: StateFlow<Int> = trackDao.getTrackCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    fun loadLibraryFolders() {
        viewModelScope.launch(ioDispatcher) {
            _libraryFolders.value = folderDao.getAllOnce().map { it.path }
        }
    }

    /** Changes are counted and committed one at a time, in call order, each against the state the last one left. */
    fun propose(change: ScopeChange) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            scopeEdits.withLock { withContext(ioDispatcher) { countAndCommit(change) } }
        }
    }

    /** Runs on the application scope, so a confirmed change and its backup outlive the screen. */
    fun confirm(backupFirst: Boolean) {
        val confirmed = _pending.value ?: return
        _pending.value = null
        applicationScope.launch(ioDispatcher) {
            if (backupFirst) {
                val result = localBackupService.writeBackup()
                _backupResult.value = result
                if (result !is BackupResult.Success) {
                    refuse()
                    return@launch
                }
            }
            scopeEdits.withLock { commit(confirmed.change, confirmed.leaving) }
        }
    }

    fun dismiss() {
        _pending.value = null
        refuse()
    }

    fun clearBackupResult() {
        _backupResult.value = null
    }

    /** Asks before a change that costs tracks, else commits it. */
    private suspend fun countAndCommit(change: ScopeChange) {
        val current = preferencesRepository.scannerPreferences.first()
        val next = change.applyTo(current)
        if (next == current) return
        val leaving = scopeImpact.leaving(current, next)
        if (leaving.isEmpty()) commit(change, agreed = emptySet()) else ask(change, leaving)
    }

    /**
     * Stores [change] if it costs no track beyond [agreed], rechecked under the folder rename lock; else asks again.
     * Stops the running scan, as the commit starts a new one.
     */
    private suspend fun commit(change: ScopeChange, agreed: Set<Long>) {
        var scanStopped = false
        val stopScan = {
            scanStopped = true
            MediaScanWorker.cancelScan(appContext)
        }
        val unforeseen = scopeLock.replacingScan(stopScan) {
            val current = preferencesRepository.scannerPreferences.first()
            val leaving = scopeImpact.leaving(current, change.applyTo(current))
            if (agreed.containsAll(leaving)) {
                preferencesRepository.updateLibraryScope(change::applyTo)
                null
            } else {
                leaving
            }
        }
        if (unforeseen != null) ask(change, unforeseen)
        if (unforeseen == null || scanStopped) {
            // Only a full scan reopens an image unchanged since the last one.
            val recut = unforeseen == null && change is ScopeChange.CueSheets
            MediaScanWorker.enqueueUserScan(appContext, forceUpdateMetadata = recut)
        }
    }

    private suspend fun ask(change: ScopeChange, leaving: Set<Long>) {
        if (!viewModelScope.isActive) {
            // The screen was closed during the backup, so no dialog can show.
            val message = AppLanguage.wrap(appContext).getString(R.string.library_scope_not_applied)
            withContext(Dispatchers.Main) { ToastManager.show(message, ToastType.WARNING) }
            return
        }
        val replaced = _pending.value?.change
        _pending.value = PendingScopeChange(change, leaving)
        // A newer draft of the same setting must not be dropped with the older one.
        if (replaced != null && replaced::class != change::class) refuse()
    }

    private fun refuse() = _refusals.update { it + 1 }
}

/** Every stop of [DurationScale] is a multiple of this, so the bands add up exactly. */
private const val DURATION_BUCKET_SEC = 5
private const val MILLIS_PER_SECOND = 1000L
private const val STOP_TIMEOUT_MS = 5000L
