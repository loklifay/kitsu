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
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import dev.loklifay.kitsu.domain.service.WaveformCacheService.Companion.cacheKey
import java.io.File
import kotlinx.coroutines.flow.first

/** Pre-generates waveforms for as much of the library as the cache has room for. */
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
        val room = waveformCacheService.roomForPass()
        if (room == 0) return emptyList()
        val queued = queueRepository.trackIdsOf(queueRepository.observeActiveQueueId().first())
        return missingWaveforms(trackDao.getAllTrackSpans(), queued, waveformCacheService.storedKeys(), room)
    }

    override suspend fun process(item: TrackSpan): Boolean =
        waveformCacheService.prepareWaveform(item.filePath, item.span)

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

/**
 * Up to [room] tracks of [library] without a waveform in [stored], the active queue first. Missing files are skipped.
 */
internal fun missingWaveforms(
    library: List<TrackSpan>,
    queued: List<Long>,
    stored: Set<String>,
    room: Int,
): List<TrackSpan> = queueFirst(library, queued) { it.id }
    .asSequence()
    .filter { track -> File(track.filePath).let { it.isFile && cacheKey(it, track.span) !in stored } }
    .take(room)
    .toList()
