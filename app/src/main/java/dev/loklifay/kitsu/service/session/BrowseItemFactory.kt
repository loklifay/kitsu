package dev.loklifay.kitsu.service.session

import android.app.Service
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.service.MediaItemMapper
import dev.loklifay.kitsu.util.Constants
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * Builds the rows a browser lists (Android Auto, a browse search). A row carries only what a listing
 * needs and names the empty artist tag itself; what is queued is built by [QueueItems].
 */
@ServiceScoped
class BrowseItemFactory @Inject constructor(
    private val service: Service,
    userPreferencesRepository: UserPreferencesRepository,
    scope: CoroutineScope,
) {

    @Volatile
    private var showCovers: Boolean = true

    init {
        userPreferencesRepository.integrationPreferences
            .map { it.androidAutoShowCovers }
            .onEach { showCovers = it }
            .launchIn(scope)
    }

    fun browsable(id: String, title: String, mediaType: Int): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
                .build(),
        )
        .build()

    fun playable(entity: TrackEntity): MediaItem = playable(
        id = entity.id,
        title = entity.title,
        artist = entity.artist,
        album = entity.album,
        artworkUri = entity.artworkUri,
        filePath = entity.filePath,
        duration = entity.duration,
        isFavorite = entity.isFavorite,
        cue = entity.cue,
    )

    fun playable(track: Track): MediaItem = playable(
        id = track.id,
        title = track.title,
        artist = track.artist,
        album = track.album,
        artworkUri = track.artworkUri,
        filePath = track.filePath,
        duration = track.duration,
        isFavorite = track.isFavorite,
        cue = track.cue,
    )

    @Suppress("LongParameterList")
    private fun playable(
        id: Long,
        title: String,
        artist: String,
        album: String?,
        artworkUri: String?,
        filePath: String,
        duration: Long,
        isFavorite: Boolean,
        cue: TrackCue?,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(MediaItemMapper.run { filePath.toMediaUri() })
        .setClippingConfiguration(MediaItemMapper.run { cue.clipping() })
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist.ifBlank { service.getString(R.string.unknown_artist) })
                .setAlbumTitle(album)
                .setArtworkUri(artworkUri.takeIf { showCovers }?.let { Uri.parse(it) })
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setDurationMs(duration)
                .setExtras(
                    Bundle().apply {
                        putLong(Constants.EXTRA_TRACK_ID, id)
                        putString(Constants.EXTRA_FILE_PATH, filePath)
                        putBoolean(Constants.EXTRA_IS_FAVORITE, isFavorite)
                        cue?.let { MediaItemMapper.run { putCue(it) } }
                    },
                )
                .build(),
        )
        .build()
}
