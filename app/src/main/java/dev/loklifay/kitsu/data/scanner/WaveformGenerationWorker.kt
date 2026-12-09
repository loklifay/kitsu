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
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackSpan
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.domain.service.DecodeAdmission.Priority
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import dev.loklifay.kitsu.domain.service.WaveformCacheService.Companion.cacheKey
import java.io.File
import kotlinx.coroutines.flow.first

/** Pre-generates waveforms for the whole library, skipping cached tracks. */
@HiltWorker
class WaveformGenerationWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val trackDao: TrackDao,
    private val queueRepository: QueueRepository,
    private val waveformCacheService: WaveformCacheService,
    progress: LibraryPassProgress,
) : DecodePassWorker<TrackSpan>(appContext, params, progress) {

    override val tag = "WaveformGenWorker"
    override val kind = LibraryPassProgress.Kind.WAVEFORMS
    override val notificationId = 1006
    override val channelId = "kitsu_waveform_gen"
    override val channelNameRes = R.string.waveform_gen_channel_name
    override val titleRes = R.string.waveform_gen_notif_title
    override val progressRes = R.string.waveform_gen_notif_progress

    override suspend fun pending(): List<TrackSpan> {
        val stored = waveformCacheService.storedKeys()
        val queued = queueRepository.trackIdsOf(queueRepository.observeActiveQueueId().first())
        return queueFirst(trackDao.getAllTrackSpans(), queued) { it.id }
            .filter { it.filePath.isNotEmpty() && cacheKey(File(it.filePath), it.span) !in stored }
    }

    override suspend fun process(item: TrackSpan): Boolean =
        waveformCacheService.getWaveform(item.filePath, item.span, Priority.BACKGROUND) != null

    override fun nameOf(item: TrackSpan): String = item.filePath

    companion object {
        private const val WORKER_TAG = "waveform_generation_worker"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<WaveformGenerationWorker>()
                .addTag(WORKER_TAG)
                // Runs several decoders over the whole library.
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .setRequiresStorageNotLow(true)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORKER_TAG, ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORKER_TAG)
        }
    }
}
