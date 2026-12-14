package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.scanner.AutoScanSchedule
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.service.ExternalMediaResolver
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.widget.WidgetPublisher
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The resets, queued with imports in [AppDataOperations]. The full one deletes everything Kitsu stored and
 * keeps the music; every writer stops first so none puts rows back into the emptied database.
 */
@Singleton
class AppDataReset @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: KitsuDatabase,
    private val preferences: UserPreferencesRepository,
    private val playbackManager: PlaybackManager,
    private val fileMutations: FileMutations,
    private val artworkCache: ArtworkCacheService,
    private val remoteArtwork: RemoteArtworkService,
    private val playlistCovers: PlaylistCoverService,
    private val waveforms: WaveformCacheService,
    private val externalMedia: ExternalMediaResolver,
    private val errorLogging: ErrorLoggingService,
    private val widgets: WidgetPublisher,
    private val autoScan: AutoScanSchedule,
    private val sleepTimer: SleepTimerService,
    private val wifiTransfer: WifiTransferService,
    private val scrobbler: ScrobblerService,
    private val operations: AppDataOperations,
) {

    suspend fun resetPreferences() {
        operations.run(AppDataOperation.ResetPreferences) {
            // The queues are kept, so the player continues in the active one.
            preferences.clearAllPreferences(keep = setOf(PreferenceKeys.ACTIVE_QUEUE_ID))
        }
    }

    suspend fun resetAll() {
        operations.run(AppDataOperation.ResetAll) { wipe() }
    }

    private suspend fun wipe() {
        // Emptied so the queue's own save has nothing left to write back.
        withContext(Dispatchers.Main) {
            sleepTimer.cancel()
            playbackManager.stopAndClear()
        }
        wifiTransfer.stopServer()
        scrobbler.stoppedFor {
            stopBackgroundWork()
            // Waits for file rewrites in flight and blocks new ones until the rows are gone.
            fileMutations.ofTree(File(File.separator)) {
                withContext(Dispatchers.IO) {
                    database.clearAllTables()
                    preferences.clearAllPreferences()
                    artworkCache.deleteAll()
                    remoteArtwork.clearDownloaded()
                    playlistCovers.deleteAll()
                    waveforms.clearCache()
                    externalMedia.clearCache()
                    errorLogging.clearLogs()
                }
            }
        }
        widgets.clear()
        autoScan.reapply()
    }

    private suspend fun stopBackgroundWork() {
        val work = WorkManager.getInstance(context)
        work.cancelAllWork()
        val stopped = withTimeoutOrNull(WORK_STOP_TIMEOUT_MS) {
            work.getWorkInfosFlow(WorkQuery.fromStates(WorkInfo.State.RUNNING)).first { it.isEmpty() }
        }
        if (stopped == null) KitsuLog.w(TAG, "Background work still running at the reset")
    }

    private companion object {
        const val TAG = "AppDataReset"

        /** A worker stops at its next cancellation check; a scan checks between files. */
        const val WORK_STOP_TIMEOUT_MS = 10_000L
    }
}
