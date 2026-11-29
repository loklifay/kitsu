package dev.loklifay.kitsu.service.session

import android.app.Service
import androidx.media3.common.MediaItem
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject

/**
 * Queue items built through the app's own mapper: a browse row lacks the album, folder and artist extras that
 * the player's links and the autoplay's genre match need.
 */
@ServiceScoped
class QueueItems @Inject constructor(private val service: Service, private val trackDao: TrackDao) {

    fun of(track: Track): MediaItem = track.toMediaItem(service.getString(R.string.unknown_artist))

    fun of(entity: TrackEntity): MediaItem = of(entity.toDomain())

    /**
     * What a controller asked to play, made playable: Android Auto sends a browse row's media id alone
     * (Media3 builds the item from `onPlayFromMediaId`), so a library id is read back from the database.
     */
    suspend fun resolve(requested: List<MediaItem>): List<MediaItem> {
        val ids = requested.filter { it.localConfiguration == null }.mapNotNull { it.libraryTrackId() }
        val rows = ids.distinct().chunked(ID_CHUNK).flatMap { trackDao.getTracksByIds(it) }.associateBy { it.id }
        val resolved = requested.mapNotNull { item ->
            val uri = item.requestMetadata.mediaUri
            when {
                item.localConfiguration != null -> item
                uri != null -> item.buildUpon().setUri(uri).build()
                else -> item.libraryTrackId()?.let(rows::get)?.let(::of)
            }
        }
        if (resolved.size < requested.size) {
            val dropped = requested.size - resolved.size
            KitsuLog.w(TAG, "$dropped requested item(s) had nothing to play", category = ErrorCategory.PLAYBACK)
        }
        return resolved
    }

    companion object {
        private const val TAG = "QueueItems"
        private const val ID_CHUNK = 500

        fun needsResolving(items: List<MediaItem>): Boolean = items.any { it.localConfiguration == null }
    }
}
