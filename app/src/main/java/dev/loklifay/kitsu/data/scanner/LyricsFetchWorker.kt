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
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.LyricsService
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.domain.service.lyricsCacheKey
import dev.loklifay.kitsu.domain.service.pickLyricsVersion

/**
 * Fetches lyrics for every library track the cache has no answer for yet. A track that brings its
 * own `.lrc` or tagged text is counted as found without a request.
 */
@HiltWorker
class LyricsFetchWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val trackDao: TrackDao,
    private val lyricsService: LyricsService,
    private val resolver: TrackLyricsResolver,
    progress: LibraryPassProgress,
) : LibraryFetchPassWorker<List<Track>, Unit>(appContext, params, progress) {

    override val tag = "LyricsFetchWorker"
    override val kind = LibraryPassProgress.Kind.LYRICS
    override val notificationId = 1009
    override val channelId = "kitsu_lyrics_fetch"
    override val channelNameRes = R.string.lyrics_fetch_channel_name
    override val titleRes = R.string.lyrics_fetch_notif_title
    override val progressRes = R.string.lyrics_fetch_notif_progress

    override suspend fun passSettings() = Unit

    override suspend fun pending(): List<List<Track>> =
        lyricsPassGroups(trackDao.getVisibleTracksList().map { it.toDomain() }, lyricsService.answeredVersions())

    override fun nameOf(item: List<Track>): String = item.first().let { "${it.artist} — ${it.title}" }

    override suspend fun fetch(item: List<Track>, settings: Unit): Boolean = resolver.prefetchCopies(item)

    companion object {
        private const val WORKER_TAG = "lyrics_fetch_worker"

        fun enqueue(context: Context, unmeteredOnly: Boolean) {
            val network = if (unmeteredOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            val request = OneTimeWorkRequestBuilder<LyricsFetchWorker>()
                .addTag(WORKER_TAG)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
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
 * The tracks the cache has no answer for, one per song version: a version on two albums is requested once.
 * Matched in Kotlin: cache keys fold with `lowercase`, which SQLite's `LOWER` does not reproduce for Cyrillic.
 */
internal fun lyricsPassGroups(
    tracks: List<Track>,
    answered: Map<Pair<String, String>, List<Long>>,
): List<List<Track>> {
    val groups = ArrayList<MutableList<Track>>()
    val bySong = HashMap<Pair<String, String>, MutableList<MutableList<Track>>>()
    for (track in tracks) {
        val key = lyricsCacheKey(track.title) to lyricsCacheKey(track.artist)
        if (pickLyricsVersion(answered[key].orEmpty(), track.duration) { it } != null) continue
        val versions = bySong.getOrPut(key) { ArrayList() }
        val copies = pickLyricsVersion(versions, track.duration) { it.first().duration }
        if (copies != null) copies += track else versions += mutableListOf(track).also(groups::add)
    }
    return groups
}
