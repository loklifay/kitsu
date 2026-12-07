package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.service.RelocatedFiles
import dev.loklifay.kitsu.domain.service.Relocation
import dev.loklifay.kitsu.domain.service.trim.ReplacedFile
import dev.loklifay.kitsu.domain.service.trim.ReplacedFiles
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.inPlaceOf
import dev.loklifay.kitsu.service.session.QueueItems
import dev.loklifay.kitsu.util.Constants
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Rebuilds queue items whose file changed under them from the rows: a trim that replaced a file in place keeps its
 * id and path, so the queue would go on with the old length and silence; a moved or renamed file leaves the old URI.
 */
@UnstableApi
@ServiceScoped
class ReplacedFileReload @Inject constructor(
    private val trackDao: TrackDao,
    private val queueItems: QueueItems,
    private val silenceBoundaries: SilenceBoundaries,
    private val castCoordinator: CastCoordinator,
    private val replacedFiles: ReplacedFiles,
    private val relocatedFiles: RelocatedFiles,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var jobs: List<Job> = emptyList()

    override fun attach(host: PlaybackHost) {
        this.host = host
        jobs = listOf(
            scope.launch { replacedFiles.events.collect(::reload) },
            scope.launch { relocatedFiles.events.collect(::follow) },
        )
    }

    override fun detach() {
        jobs.forEach { it.cancel() }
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
            replaceAll(player, { entry -> item.takeIf { entry.libraryTrackId() == trackId } }) { positionMs ->
                replaced.plan.mapPosition(positionMs * MICROS_PER_MILLI)?.div(MICROS_PER_MILLI)
            }
        }
    }

    /** The playing copy goes on from the same moment in the file at its new path. */
    private fun follow(relocation: Relocation) {
        scope.launch {
            val player = host?.sessionPlayer ?: return@launch
            val ids = (0 until player.mediaItemCount).map(player::getMediaItemAt)
                .filter { relocation.covers(it) }
                .mapNotNullTo(HashSet()) { it.libraryTrackId() }
            if (ids.isEmpty()) return@launch
            val rows = withContext(ioDispatcher) {
                ids.chunked(SQL_BIND_CHUNK).flatMap { trackDao.getTracksByIds(it) }
            }.associateBy(TrackEntity::id)
            val items = rows.mapValues { (_, row) -> queueItems.of(row) }
            replaceAll(
                player,
                replacementOf = { entry -> entry.takeIf { relocation.covers(it) }?.libraryTrackId()?.let(items::get) },
                playingAt = { it },
            )
        }
    }

    /**
     * Replaces every item [replacementOf] answers for, keeping a long queue's source place; the playing one is sought
     * to where [playingAt] maps its position. While casting it is left to the receiver.
     */
    private fun replaceAll(
        player: Player,
        replacementOf: (MediaItem) -> MediaItem?,
        playingAt: (positionMs: Long) -> Long?,
    ) {
        // A Cast queue replaces by removing and adding, which restarts the playing track on the receiver.
        val skipPlaying = castCoordinator.isCasting
        for (index in 0 until player.mediaItemCount) {
            val current = index == player.currentMediaItemIndex
            val entry = player.getMediaItemAt(index)
            val replacement = replacementOf(entry)?.takeUnless { skipPlaying && current } ?: continue
            val positionMs = if (current) playingAt(player.currentPosition) else null
            // A long queue's feeder and its stored rows find the entry by its place in the source list.
            player.replaceMediaItem(index, replacement.inPlaceOf(entry))
            if (current) player.seekTo(index, positionMs ?: C.TIME_UNSET)
        }
    }

    private fun Relocation.covers(item: MediaItem): Boolean =
        covers(item.libraryTrackId(), item.mediaMetadata.extras?.getString(Constants.EXTRA_FILE_PATH))
}

private const val MICROS_PER_MILLI = 1_000L
