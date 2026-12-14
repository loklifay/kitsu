package dev.loklifay.kitsu.service.playback

import android.database.sqlite.SQLiteException
import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.service.MediaItemMapper.isFavorite
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class Favorite(val trackId: Long, val isFavorite: Boolean)

/**
 * The playing track's heart for the player, the notification and the widgets; follows the library row.
 * The queue item's own flag is a copy that a Cast queue cannot update.
 */
@Singleton
class NowPlayingFavorite @Inject constructor(
    private val trackDao: TrackDao,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val _current = MutableStateFlow<Favorite?>(null)

    /** Null while no library track plays or its row is not read yet. */
    val current: StateFlow<Favorite?> = _current.asStateFlow()

    private var followed: Long? = null

    /** Hearts set but not written yet, by track; the row still holds the old value. */
    private val unwritten = HashMap<Long, Int>()
    private val writes = Mutex()

    /** Follows [trackId]'s row until cancelled. */
    suspend fun follow(trackId: Long?) {
        synchronized(this) {
            followed = trackId
            _current.value = _current.value?.takeIf { it.trackId == trackId }
        }
        if (trackId != null) trackDao.observeFavorite(trackId).collect { settle(trackId, it) }
    }

    /** Shown at once; the row decides once the write is over, failed or not. */
    fun set(trackId: Long, isFavorite: Boolean) {
        synchronized(this) {
            unwritten.merge(trackId, 1, Int::plus)
            if (trackId == followed) _current.value = Favorite(trackId, isFavorite)
        }
        // Undispatched, so quick presses take the lock in order.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            writes.withLock { write(trackId, isFavorite) }
            synchronized(this@NowPlayingFavorite) {
                unwritten.computeIfPresent(trackId) { _, count -> (count - 1).takeIf { it > 0 } }
            }
            settle(trackId, trackDao.observeFavorite(trackId).first())
        }
    }

    fun of(item: MediaItem?): Boolean {
        if (item == null) return false
        return current.value?.takeIf { it.trackId == item.libraryTrackId() }?.isFavorite ?: item.isFavorite()
    }

    private suspend fun write(trackId: Long, isFavorite: Boolean) = withContext(ioDispatcher) {
        try {
            trackDao.setFavorite(trackId, isFavorite)
        } catch (e: SQLiteException) {
            KitsuLog.w(TAG, "The favourite was not saved for track $trackId", e, ErrorCategory.PLAYBACK)
        }
    }

    /** A null [stored] is a deleted row and counts as no favourite. */
    @Synchronized
    private fun settle(trackId: Long, stored: Boolean?) {
        if (trackId == followed && trackId !in unwritten) _current.value = Favorite(trackId, stored == true)
    }

    private companion object {
        const val TAG = "NowPlayingFavorite"
    }
}
