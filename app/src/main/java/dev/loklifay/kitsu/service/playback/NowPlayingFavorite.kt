package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.service.MediaItemMapper.isFavorite
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import javax.inject.Inject

/**
 * Favourite flag of the playing track for remote playback: a Cast queue replaces an item by removing and
 * re-adding it, which restarts the track, so the toggled flag is kept here and hearts read it through [of].
 */
@ServiceScoped
class NowPlayingFavorite @Inject constructor() {

    private var trackId: Long? = null
    private var favorite = false

    fun set(trackId: Long, isFavorite: Boolean) {
        this.trackId = trackId
        favorite = isFavorite
    }

    /** Another track is playing; its own item carries the flag again. */
    fun forget() {
        trackId = null
    }

    fun of(item: MediaItem?): Boolean {
        if (item == null) return false
        val remembered = trackId ?: return item.isFavorite()
        return if (item.libraryTrackId() == remembered) favorite else item.isFavorite()
    }
}
