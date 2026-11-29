package dev.loklifay.kitsu.data.scanner

import android.content.Context
import androidx.work.WorkerParameters
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import kotlinx.coroutines.flow.first

/** The album and artist image passes: both run only while auto-fetch is on, over the sources picked for it. */
abstract class ImageFetchPassWorker<T>(
    appContext: Context,
    params: WorkerParameters,
    private val userPreferencesRepository: UserPreferencesRepository,
    progress: LibraryPassProgress,
) : LibraryFetchPassWorker<T, List<String>>(appContext, params, progress) {

    override val channelId = "kitsu_artwork_fetch"
    override val channelNameRes = R.string.artwork_fetch_channel_name

    override suspend fun passSettings(): List<String>? {
        val scanner = userPreferencesRepository.scannerPreferences.first()
        return scanner.albumArtSources.takeIf { scanner.autoFetchAlbumArt && it.isNotEmpty() }
    }

    override suspend fun fetch(item: T, settings: List<String>): Boolean = fetchImage(item, sources = settings)

    /** True when an image was found and stored. */
    protected abstract suspend fun fetchImage(item: T, sources: List<String>): Boolean
}
