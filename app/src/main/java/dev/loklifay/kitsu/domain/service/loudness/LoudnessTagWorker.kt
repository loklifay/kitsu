package dev.loklifay.kitsu.domain.service.loudness

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.scanner.createWorkerProgressChannel
import dev.loklifay.kitsu.data.scanner.trySetForeground
import dev.loklifay.kitsu.data.scanner.workerProgressForegroundInfo
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.WorkerIdsFile
import java.io.File

/**
 * Writes Kitsu's loudness measurement into the tags of the given tracks, replanned here so files changed since the
 * request are written as they are now. Rewrite consent must already be granted; a worker has no UI to request it.
 */
@HiltWorker
class LoudnessTagWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val writer: LoudnessTagWriter,
    private val progress: LibraryPassProgress,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val idsFile = inputData.getString(KEY_IDS_FILE)?.let(::File) ?: return Result.failure()
        val trackIds = WorkerIdsFile.consume(idsFile) ?: run {
            KitsuLog.w(TAG, "The batch already ran once; not writing it again", category = ErrorCategory.FILE_SYSTEM)
            return Result.failure()
        }
        val source = LoudnessSource.fromKey(inputData.getString(KEY_SOURCE))

        val writes = writer.plan(trackIds, source)
        val total = writes.size
        if (total == 0) {
            progress.complete(KIND, 0)
            return Result.success()
        }
        appContext.createWorkerProgressChannel(CHANNEL_ID, R.string.loudness_tags_channel_name)
        progress.start(KIND, total)
        trySetForeground(foregroundInfo(0, total), TAG)
        var done = 0
        var found = 0
        return try {
            writer.write(writes, isStopped = { isStopped }) { written ->
                done++
                if (written) found++
                progress.update(KIND, done, found)
                if (done % NOTIFY_EVERY == 0 || done == total) {
                    trySetForeground(foregroundInfo(done, total), TAG, quiet = true)
                }
            }
            if (!isStopped) progress.complete(KIND, found)
            Result.success()
        } finally {
            progress.finish(KIND)
        }
    }

    private fun foregroundInfo(done: Int, total: Int) = appContext.workerProgressForegroundInfo(
        channelId = CHANNEL_ID,
        notificationId = NOTIFICATION_ID,
        titleRes = R.string.loudness_tags_notif_title,
        progressRes = R.string.loudness_analysis_notif_progress,
        done = done,
        total = total,
    )

    companion object {
        private const val TAG = "LoudnessTagWorker"
        private const val WORKER_TAG = "loudness_tag_worker"
        private const val CHANNEL_ID = "kitsu_loudness_tags"
        private const val NOTIFICATION_ID = 1013
        private const val NOTIFY_EVERY = 5
        private const val KEY_IDS_FILE = "ids_file"
        private const val IDS_FOLDER = "loudness_tags"
        private const val KEY_SOURCE = "source"
        val KIND = LibraryPassProgress.Kind.LOUDNESS_TAGS

        /** A second request queues behind one under way; false, with nothing queued, if the ids were not written. */
        suspend fun enqueue(context: Context, trackIds: Collection<Long>, source: LoudnessSource): Boolean {
            val idsFile = WorkerIdsFile.write(context, IDS_FOLDER, trackIds) ?: return false
            val request = OneTimeWorkRequestBuilder<LoudnessTagWorker>()
                .addTag(WORKER_TAG)
                .setInputData(workDataOf(KEY_IDS_FILE to idsFile.path, KEY_SOURCE to source.key))
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORKER_TAG, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            return true
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORKER_TAG)
        }
    }
}
