package dev.loklifay.kitsu.data.scanner

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.MediaScannerService
import dev.loklifay.kitsu.domain.service.OutputLevelling
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** Brings cue images in line with their sheets after a file change in shared storage; cheap, so no notification. */
@HiltWorker
class CueSheetCheckWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val mediaScannerService: MediaScannerService,
    private val playlistRepository: PlaylistRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val outputLevelling: OutputLevelling,
) : CoroutineWorker(appContext, params) {

    // A worker must return a Result, not throw.
    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result = try {
        val request = preferencesRepository.scannerPreferences.first().toScanRequest()
        val read = mediaScannerService.refreshCueSheets(request)
        if (read > 0) {
            KitsuLog.i(TAG, "Images read again for a changed cue sheet: $read")
            playlistRepository.refreshAllSmartPlaylists()
            if (outputLevelling.isActive()) {
                LoudnessAnalysisWorker.enqueue(appContext, afterRunning = true)
            }
        }
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        KitsuLog.w(TAG, "Cue sheet check failed", e, category = ErrorCategory.SCANNER)
        Result.failure()
    }

    companion object {
        private const val TAG = "CueSheetCheckWorker"
        private const val WORK_NAME = "cue_sheet_check"

        /** Queues behind a running check so that it is not cancelled midway through an image. */
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<CueSheetCheckWorker>().addTag(WORK_NAME).build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
