package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackPath
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import dev.loklifay.kitsu.data.scanner.cue.CueSheetIndex
import dev.loklifay.kitsu.data.scanner.cue.cuts
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.DurationScale
import dev.loklifay.kitsu.domain.service.BackupResult
import dev.loklifay.kitsu.domain.service.LocalBackupService
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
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

/** A change that would take tracks out of the library, held until the user confirms it. */
data class PendingScopeChange(val change: ScopeChange, val tracksLeaving: Int)

/**
 * How many of [libraryPaths] the library would no longer hold under [next]; [outsideDuration] are the
 * paths the next scan's duration filter drops.
 */
internal fun tracksLeaving(
    library: List<TrackPath>,
    next: ScannerPreferences,
    outsideDuration: Set<Long> = emptySet(),
): Int {
    val scope = next.toScanRequest().scope
    return library.count { it.id in outsideDuration || !scope.admitsFile(it.filePath) }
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
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val scopeEdits = Mutex()

    private val _pending = MutableStateFlow<PendingScopeChange?>(null)
    val pending: StateFlow<PendingScopeChange?> = _pending.asStateFlow()

    private val _backupResult = MutableStateFlow<BackupResult?>(null)
    val backupResult: StateFlow<BackupResult?> = _backupResult.asStateFlow()

    private val _libraryFolders = MutableStateFlow<List<String>>(emptyList())

    /** Every folder the library has held tracks in, for previewing what a hidden-folder rule would take. */
    val libraryFolders: StateFlow<List<String>> = _libraryFolders.asStateFlow()

    /** Tracks per band of [DurationScale], for the histogram over the duration range. */
    val durationBands: StateFlow<IntArray> = trackDao.getDurationBuckets(DURATION_BUCKET_SEC * MILLIS_PER_SECOND)
        .map { buckets -> DurationScale.histogram(buckets.associate { it.bucket to it.count }, DURATION_BUCKET_SEC) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), IntArray(0))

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

    fun confirm(backupFirst: Boolean) {
        val change = _pending.value?.change ?: return
        _pending.value = null
        viewModelScope.launch(ioDispatcher) {
            if (backupFirst) {
                val result = localBackupService.writeBackup()
                _backupResult.value = result
                if (result !is BackupResult.Success) return@launch
            }
            scopeEdits.withLock { commit(change) }
        }
    }

    fun dismiss() {
        _pending.value = null
    }

    fun clearBackupResult() {
        _backupResult.value = null
    }

    /**
     * The rows a change of the cue setting replaces: every sheet track when sheets stop being read, and
     * every image a sheet would cut when they start. Found the way the scanner's index finds them.
     */
    private suspend fun cueRowsReplaced(enabled: Boolean): Int = if (enabled) {
        val sheets = CueSheetIndex()
        trackDao.getWholeFileLengths().count { sheets.bindingFor(it.filePath)?.cuts(it.durationMs) == true }
    } else {
        trackDao.countCueTracks()
    }

    private suspend fun countAndCommit(change: ScopeChange) {
        val current = preferencesRepository.scannerPreferences.first()
        val next = change.applyTo(current)
        if (next == current) return
        val request = next.toScanRequest()
        val outsideDuration = trackDao
            .getIdsOutsideDurationRange(request.minDurationMs, request.maxDurationMs)
            .toSet()
        val leaving = if (change is ScopeChange.CueSheets) {
            cueRowsReplaced(change.enabled)
        } else {
            tracksLeaving(trackDao.getAllTrackPaths(), next, outsideDuration)
        }
        if (leaving == 0) commit(change) else _pending.value = PendingScopeChange(change, leaving)
    }

    private suspend fun commit(change: ScopeChange) {
        preferencesRepository.updateLibraryScope(change::applyTo)
        // An image unchanged since the last scan is not reopened by an ordinary one: only a full scan cuts it.
        MediaScanWorker.enqueueUserScan(appContext, forceUpdateMetadata = change is ScopeChange.CueSheets)
    }
}

/** Every stop of [DurationScale] is a multiple of this, so the bands add up exactly. */
private const val DURATION_BUCKET_SEC = 5
private const val MILLIS_PER_SECOND = 1000L
private const val STOP_TIMEOUT_MS = 5000L
