package dev.loklifay.kitsu.data.scanner

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ScanProgress
import dev.loklifay.kitsu.domain.service.ExtendedTagsSync
import dev.loklifay.kitsu.domain.service.FolderMoves
import dev.loklifay.kitsu.domain.service.MediaScannerService
import dev.loklifay.kitsu.domain.service.OutputLevelling
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Every scan runs here, whichever screen asked for it: a `viewModelScope` dies with the screen that
 * started it, so leaving the library screen or backgrounding the app would cancel the walk.
 */
@HiltWorker
class MediaScanWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val mediaScannerService: MediaScannerService,
    private val preferencesRepository: UserPreferencesRepository,
    private val extendedTagsSync: ExtendedTagsSync,
    private val outputLevelling: OutputLevelling,
    private val scopeLock: LibraryScopeLock,
    private val folderMoves: FolderMoves,
) : CoroutineWorker(appContext, workerParams) {

    // A worker must return a Result, not throw.
    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result = coroutineScope {
        appContext.createWorkerProgressChannel(
            Constants.SCAN_NOTIFICATION_CHANNEL_ID,
            R.string.notification_channel_scan,
        )
        publishProgress(0, 0)
        val notifier = launch { keepNotificationCurrent() }

        // Starts the extended-tag read of new rows when the scan runs in a process the app never opened.
        extendedTagsSync.start()
        try {
            val isQuickRescan = inputData.getBoolean(KEY_QUICK_RESCAN, false)
            val forceUpdateMetadata = inputData.getBoolean(KEY_FORCE_METADATA, false)
            val result = scopeLock.scanning {
                // Must precede reading the scope: a half-done folder rename would get its rows pruned.
                folderMoves.completePending()
                val request = preferencesRepository.scannerPreferences.first()
                    .toScanRequest(forceUpdateMetadata = forceUpdateMetadata)
                if (isQuickRescan) {
                    mediaScannerService.quickRescan(request)
                } else {
                    mediaScannerService.scanLibrary(request)
                }
            }

            KitsuLog.d(
                TAG,
                "Scan completed: +${result.tracksAdded} updated=${result.tracksUpdated} -${result.tracksRemoved}",
            )
            if (result.tracksAdded + result.tracksUpdated > 0 && outputLevelling.isActive()) {
                LoudnessAnalysisWorker.enqueue(appContext, afterRunning = true)
            }
            Result.success(
                workDataOf(
                    KEY_TRACKS_ADDED to result.tracksAdded,
                    KEY_TRACKS_UPDATED to result.tracksUpdated,
                    KEY_TRACKS_REMOVED to result.tracksRemoved,
                    KEY_DURATION_MS to result.durationMs,
                ),
            )
        } catch (e: CancellationException) {
            // A user scan replaces a running one; being replaced or stopped is not a failure.
            throw e
        } catch (e: Exception) {
            KitsuLog.e(TAG, "Scan worker failed", e, category = ErrorCategory.SCANNER)
            Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Unknown error")))
        } finally {
            notifier.cancel()
        }
    }

    /** Mirrors the scanner's progress into the notification, the only feedback in the background. */
    private suspend fun keepNotificationCurrent() {
        mediaScannerService.scanProgress
            .map { progress ->
                val scanning = progress as? ScanProgress.Scanning
                ScanCounts(scanning?.scannedCount ?: 0, scanning?.totalEstimate ?: 0)
            }
            .distinctUntilChanged { old, new ->
                old.total == new.total && new.done - old.done < NOTIFY_EVERY
            }
            .collect { publishProgress(it.done, it.total) }
    }

    private suspend fun publishProgress(done: Int, total: Int) {
        trySetForeground(createForegroundInfo(done, total), TAG, quiet = done > 0)
    }

    private fun createForegroundInfo(done: Int, total: Int): ForegroundInfo = appContext.workerProgressForegroundInfo(
        channelId = Constants.SCAN_NOTIFICATION_CHANNEL_ID,
        notificationId = Constants.SCAN_NOTIFICATION_ID,
        titleRes = R.string.scan_notif_title,
        progressRes = R.string.scan_notif_progress,
        done = done,
        total = total,
    )

    private data class ScanCounts(val done: Int, val total: Int)

    companion object {
        private const val TAG = "MediaScanWorker"
        private const val NOTIFY_EVERY = 25

        const val KEY_QUICK_RESCAN = "quick_rescan"
        const val KEY_FORCE_METADATA = "force_metadata"
        const val KEY_TRACKS_ADDED = "tracks_added"
        const val KEY_TRACKS_UPDATED = "tracks_updated"
        const val KEY_TRACKS_REMOVED = "tracks_removed"
        const val KEY_DURATION_MS = "duration_ms"
        const val KEY_ERROR = "error"

        /** A rescan the app decided on its own; an already running scan is left alone. */
        fun enqueueQuickRescan(context: Context) {
            enqueue(context, quick = true, forceUpdateMetadata = false, policy = ExistingWorkPolicy.KEEP)
        }

        /** The "scan on start" setting; unique work keeps it from racing an observer rescan. */
        fun enqueueStartupScan(context: Context) {
            enqueue(context, quick = false, forceUpdateMetadata = false, policy = ExistingWorkPolicy.KEEP)
        }

        /** A scan the user asked for; replaces a running automatic scan so a full rescan is never dropped. */
        fun enqueueUserScan(context: Context, quick: Boolean = false, forceUpdateMetadata: Boolean = false) {
            enqueue(context, quick, forceUpdateMetadata, ExistingWorkPolicy.REPLACE)
        }

        private fun enqueue(
            context: Context,
            quick: Boolean,
            forceUpdateMetadata: Boolean,
            policy: ExistingWorkPolicy,
        ) {
            val request = OneTimeWorkRequestBuilder<MediaScanWorker>()
                .addTag(Constants.SCAN_WORKER_TAG)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInputData(
                    workDataOf(
                        KEY_QUICK_RESCAN to quick,
                        KEY_FORCE_METADATA to forceUpdateMetadata,
                    ),
                )
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(Constants.SCAN_WORKER_TAG, policy, request)
        }

        fun cancelScan(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(Constants.SCAN_WORKER_TAG)
        }
    }
}
