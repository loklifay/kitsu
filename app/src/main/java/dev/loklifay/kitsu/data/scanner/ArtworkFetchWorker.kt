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
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.RemoteArtworkService

/** Downloads a cover for every album that has none, from the sources enabled in library settings. */
@HiltWorker
class ArtworkFetchWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val albumDao: AlbumDao,
    private val trackDao: TrackDao,
    private val musicBrainzDao: TrackMusicBrainzDao,
    private val remoteArtworkService: RemoteArtworkService,
    userPreferencesRepository: UserPreferencesRepository,
    progress: LibraryPassProgress,
) : ImageFetchPassWorker<AlbumEntity>(appContext, params, userPreferencesRepository, progress) {

    override val tag = "ArtworkFetchWorker"
    override val kind = LibraryPassProgress.Kind.ALBUMS
    override val notificationId = 1007
    override val titleRes = R.string.artwork_fetch_notif_title
    override val progressRes = R.string.artwork_fetch_notif_progress

    override suspend fun pending(): List<AlbumEntity> = albumDao.getAlbumsWithoutArtwork()

    override fun nameOf(item: AlbumEntity): String = item.name

    override suspend fun fetchImage(item: AlbumEntity, sources: List<String>): Boolean {
        val uri = remoteArtworkService.fetchAlbumCover(
            album = item.name,
            artist = item.albumArtist ?: item.artist,
            sources = sources,
            musicBrainz = musicBrainzDao.releaseOfAlbum(item.id)?.toDomain(),
        ) ?: return false
        albumDao.updateArtwork(item.id, uri)
        trackDao.fillMissingArtworkForAlbum(item.id, uri)
        return true
    }

    companion object {
        private const val WORKER_TAG = "artwork_fetch_worker"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<ArtworkFetchWorker>()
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
