package dev.loklifay.kitsu.data.scanner

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.ArtistDao
import dev.loklifay.kitsu.data.local.entity.ArtistEntity
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.RemoteArtworkService

/** Downloads a photo for every artist that has none; separate work from the album pass. */
@HiltWorker
class ArtistImageFetchWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val artistDao: ArtistDao,
    private val remoteArtworkService: RemoteArtworkService,
    userPreferencesRepository: UserPreferencesRepository,
    progress: LibraryPassProgress,
) : ImageFetchPassWorker<ArtistEntity>(appContext, params, userPreferencesRepository, progress) {

    override val tag = "ArtistImageFetchWorker"
    override val kind = LibraryPassProgress.Kind.ARTISTS
    override val notificationId = 1008
    override val titleRes = R.string.artist_image_fetch_notif_title
    override val progressRes = R.string.artist_image_fetch_notif_progress

    override suspend fun pending(): List<ArtistEntity> = artistDao.getArtistsWithoutArtwork()

    override fun nameOf(item: ArtistEntity): String = item.name

    override suspend fun fetchImage(item: ArtistEntity, sources: List<String>): Boolean {
        val uri = remoteArtworkService.fetchArtistImage(item.name, sources) ?: return false
        artistDao.updateArtwork(item.id, uri)
        return true
    }

    companion object {
        private const val WORKER_TAG = "artist_image_fetch_worker"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<ArtistImageFetchWorker>()
                .addTag(WORKER_TAG)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORKER_TAG, ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORKER_TAG)
        }
    }
}
