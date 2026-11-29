package dev.loklifay.kitsu.data.scanner

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.LoudnessCandidate
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.loudness.TrackLoudnessMeasurer
import kotlinx.coroutines.flow.first

/**
 * Measures loudness for files without ReplayGain tags, or for all files when the measurement takes priority over
 * tags. Tags never read are read first; with tags trusted, tagged files are skipped.
 */
@HiltWorker
class LoudnessAnalysisWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val loudnessDao: TrackLoudnessDao,
    private val queueRepository: QueueRepository,
    private val measurer: TrackLoudnessMeasurer,
    private val preferences: UserPreferencesRepository,
    progress: LibraryPassProgress,
) : DecodePassWorker<LoudnessCandidate>(appContext, params, progress) {

    override val tag = "LoudnessWorker"
    override val kind = LibraryPassProgress.Kind.LOUDNESS
    override val notificationId = 1010
    override val channelId = "kitsu_loudness_analysis"
    override val channelNameRes = R.string.loudness_analysis_channel_name
    override val titleRes = R.string.loudness_analysis_notif_title
    override val progressRes = R.string.loudness_analysis_notif_progress

    /** Read once per pass; switching the source enqueues a new pass. */
    private var source = LoudnessSource.TAGS

    override suspend fun pending(): List<LoudnessCandidate> {
        source = preferences.playbackPreferences.first().loudnessSource
        val queued = queueRepository.trackIdsOf(queueRepository.observeActiveQueueId().first())
        return queueFirst(loudnessDao.pending(includeTagged = source == LoudnessSource.MEASUREMENT), queued) {
            it.trackId
        }
    }

    override suspend fun process(item: LoudnessCandidate): Boolean = measurer.measurePending(item, source)

    override fun nameOf(item: LoudnessCandidate): String = item.filePath

    companion object {
        private const val WORKER_TAG = "loudness_analysis_worker"

        /** [afterRunning] queues a pass behind one already under way, for tracks a scan or a new source adds. */
        fun enqueue(context: Context, afterRunning: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<LoudnessAnalysisWorker>()
                .addTag(WORKER_TAG)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            val policy = if (afterRunning) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
            WorkManager.getInstance(context).enqueueUniqueWork(WORKER_TAG, policy, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORKER_TAG)
        }
    }
}
