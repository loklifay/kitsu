package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.service.trim.ReplacedFile
import dev.loklifay.kitsu.domain.service.trim.ReplacedFiles
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.inPlaceOf
import dev.loklifay.kitsu.service.session.QueueItems
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A trim that replaced a file in place keeps the track's id and path, so the queue would go on with the
 * old length and silence. This rebuilds the queue's items for that track from the rescanned row.
 */
@UnstableApi
@ServiceScoped
class ReplacedFileReload @Inject constructor(
    private val trackDao: TrackDao,
    private val queueItems: QueueItems,
    private val silenceBoundaries: SilenceBoundaries,
    private val castCoordinator: CastCoordinator,
    private val replacedFiles: ReplacedFiles,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var job: Job? = null

    override fun attach(host: PlaybackHost) {
        this.host = host
        job = scope.launch { replacedFiles.events.collect(::reload) }
    }

    override fun detach() {
        job?.cancel()
        host = null
    }

    /** The playing copy resumes where its moment went in the new file, or at its start if it was cut away. */
    private fun reload(replaced: ReplacedFile) {
        val trackId = replaced.trackId
        silenceBoundaries.forget(trackId)
        scope.launch {
            val row = withContext(ioDispatcher) { trackDao.getTrackById(trackId) } ?: return@launch
            val player = host?.sessionPlayer ?: return@launch
            // ProgressiveMediaSource updates an item in place when URI and cache key match: it would keep the old file.
            val item = queueItems.of(row).buildUpon()
                .setCustomCacheKey("${row.filePath}#${row.dateModified}")
                .build()
            // A Cast queue replaces by removing and adding, which restarts the playing track on the receiver.
            val skipPlaying = castCoordinator.isCasting
            val indices = (0 until player.mediaItemCount).filter { index ->
                player.getMediaItemAt(index).libraryTrackId() == trackId &&
                    !(skipPlaying && index == player.currentMediaItemIndex)
            }
            for (index in indices) {
                val current = index == player.currentMediaItemIndex
                val positionMs = if (current) {
                    replaced.plan.mapPosition(player.currentPosition * MICROS_PER_MILLI)?.div(MICROS_PER_MILLI)
                } else {
                    null
                }
                // A long queue's feeder and its stored rows find the entry by its place in the source list.
                player.replaceMediaItem(index, item.inPlaceOf(player.getMediaItemAt(index)))
                if (current) player.seekTo(index, positionMs ?: C.TIME_UNSET)
            }
        }
    }
}

private const val MICROS_PER_MILLI = 1_000L
