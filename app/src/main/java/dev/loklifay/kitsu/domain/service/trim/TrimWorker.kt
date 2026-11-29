package dev.loklifay.kitsu.domain.service.trim

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.scanner.createWorkerProgressChannel
import dev.loklifay.kitsu.data.scanner.workerProgressForegroundInfo
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.WorkerIdsFile
import java.io.File

/**
 * Trims many tracks the same way in the background. A track too short is left alone; a re-encode-only format is
 * saved as a copy. Rewrite consent must already be granted; a worker has no UI to request it.
 */
@HiltWorker
class TrimWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val trackDao: TrackDao,
    private val audioTrimmer: AudioTrimmer,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val idsFile = inputData.getString(KEY_IDS_FILE)?.let(::File) ?: return Result.failure()
        // Read once: a run restarted after the process died must not trim what it already replaced.
        val trackIds = WorkerIdsFile.consume(idsFile) ?: run {
            KitsuLog.w(TAG, "The batch already ran once; not trimming it again", category = ErrorCategory.FILE_SYSTEM)
            return Result.failure()
        }
        val headUs = inputData.getLong(KEY_HEAD_MS, 0) * MICROS_PER_MILLI
        val tailUs = inputData.getLong(KEY_TAIL_MS, 0) * MICROS_PER_MILLI
        val mode = TrimMode.valueOf(inputData.getString(KEY_MODE) ?: TrimMode.COPY.name)

        appContext.createWorkerProgressChannel(CHANNEL_ID, R.string.trim_channel_name)
        showProgress(0, trackIds.size)
        var trimmed = 0
        trackIds.forEachIndexed { index, trackId ->
            if (isStopped) return Result.success()
            // A cue track's file is the whole image: it is never cut, whoever asked.
            val track = trackDao.getTrackById(trackId)?.takeIf { it.cue == null }
            val durationUs = (track?.duration ?: 0L) * MICROS_PER_MILLI
            if (track != null && durationUs > headUs + tailUs) {
                val plan = TrimPlan.edges(durationUs, headUs, tailUs)
                var result = audioTrimmer.trim(track.id, track.filePath, plan, mode)
                // A format that only re-encodes cannot replace its file, so it becomes a copy.
                if (result == TrimResult.Failed(TrimFailure.REPLACE_NEEDS_LOSSLESS)) {
                    result = audioTrimmer.trim(track.id, track.filePath, plan, TrimMode.COPY)
                }
                if (result is TrimResult.Done) trimmed++
            }
            showProgress(index + 1, trackIds.size)
        }
        notifyDone(trimmed, trackIds.size)
        return Result.success()
    }

    /** Android 12+ refuses a foreground start from the background; the batch runs on without the notification. */
    private suspend fun showProgress(done: Int, total: Int) {
        try {
            setForeground(foregroundInfo(done, total))
        } catch (e: IllegalStateException) {
            KitsuLog.i(TAG, "No progress notification: ${e.message}")
        }
    }

    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo = appContext.workerProgressForegroundInfo(
        channelId = CHANNEL_ID,
        notificationId = PROGRESS_NOTIFICATION_ID,
        titleRes = R.string.trim_notif_title,
        progressRes = R.string.trim_notif_progress,
        done = done,
        total = total,
    )

    private fun notifyDone(trimmed: Int, total: Int) {
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_music_note)
            .setContentTitle(appContext.getString(R.string.trim_notif_done_title))
            .setContentText(appContext.getString(R.string.trim_notif_done, trimmed, total))
            .setAutoCancel(true)
            .build()
        appContext.getSystemService(NotificationManager::class.java).notify(DONE_NOTIFICATION_ID, notification)
    }

    companion object {
        private const val TAG = "TrimWorker"
        private const val CHANNEL_ID = "kitsu_trim"
        private const val PROGRESS_NOTIFICATION_ID = 1012
        private const val DONE_NOTIFICATION_ID = 1011
        private const val KEY_IDS_FILE = "ids_file"
        private const val IDS_FOLDER = "trim"
        private const val KEY_HEAD_MS = "head_ms"
        private const val KEY_TAIL_MS = "tail_ms"
        private const val KEY_MODE = "mode"
        private const val MICROS_PER_MILLI = 1_000L

        /** False, with nothing queued, when the ids could not be handed over. */
        suspend fun enqueue(
            context: Context,
            trackIds: Collection<Long>,
            headMs: Long,
            tailMs: Long,
            mode: TrimMode,
        ): Boolean {
            val idsFile = WorkerIdsFile.write(context, IDS_FOLDER, trackIds) ?: return false
            val request = OneTimeWorkRequestBuilder<TrimWorker>()
                .setInputData(
                    workDataOf(
                        KEY_IDS_FILE to idsFile.path,
                        KEY_HEAD_MS to headMs,
                        KEY_TAIL_MS to tailMs,
                        KEY_MODE to mode.name,
                    ),
                )
                .build()
            WorkManager.getInstance(context).enqueue(request)
            return true
        }
    }
}
