package dev.loklifay.kitsu.service.session

import android.app.Service
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.ArtistDao
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.inIdOrder
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * The content tree external controllers see (Android Auto, WearOS, voice search). A child id carries its
 * parent as a prefix.
 */
@ServiceScoped
class MediaBrowseTree @Inject constructor(
    private val service: Service,
    private val items: BrowseItemFactory,
    private val trackDao: TrackDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val playlistDao: PlaylistDao,
    private val playlistRepository: PlaylistRepository,
    private val playbackHistoryDao: PlaybackHistoryDao,
    private val trackRepository: TrackRepository,
    private val trackOrders: TrackOrderRepository,
) {

    fun root(): MediaItem = MediaItem.Builder()
        .setMediaId(BROWSE_ROOT)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(service.getString(R.string.app_name))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build(),
        )
        .build()

    /** Android Auto reads the layout hints off the root; without them every row falls back to a list. */
    fun rootExtras(): Bundle = Bundle().apply {
        putBoolean(CONTENT_STYLE_SUPPORTED, true)
        putInt(CONTENT_STYLE_BROWSABLE_HINT, CONTENT_STYLE_GRID)
        putInt(CONTENT_STYLE_PLAYABLE_HINT, CONTENT_STYLE_LIST)
    }

    /**
     * One page of a node's children, paged in SQL because thirty thousand rows exceed what a Binder transaction
     * to the car can carry. Composers are ordered in Kotlin (SQLite cannot match Unicode), so they slice a loaded list.
     */
    suspend fun children(parentId: String, page: Int, pageSize: Int): List<MediaItem> {
        val bounds = BrowsePage(page, pageSize)
        val limit = bounds.limit
        val offset = bounds.offset
        return when (parentId) {
            BROWSE_ROOT -> rootChildren().page(bounds)

            BROWSE_COMPOSERS -> composers().page(bounds).map { composer ->
                // A name may hold any character, a "/" included, so it travels encoded.
                val id = "$BROWSE_COMPOSERS/${Uri.encode(composer.name)}"
                items.browsable(id, composer.name, MediaMetadata.MEDIA_TYPE_ARTIST)
            }

            BROWSE_RECENTLY_PLAYED ->
                playbackHistoryDao.getRecentTracks(BROWSE_RECENT_LIMIT).page(bounds).map(items::playable)

            BROWSE_FAVORITES -> trackDao.getFavoriteTracksPage(limit, offset).map(items::playable)

            BROWSE_ALL_TRACKS -> trackDao.getVisibleTracksPage(limit, offset).map(items::playable)

            BROWSE_ALBUMS -> albumDao.getAlbumsPage(limit, offset).map { entity ->
                items.browsable("$BROWSE_ALBUMS/${entity.id}", entity.name, MediaMetadata.MEDIA_TYPE_ALBUM)
            }

            BROWSE_ARTISTS -> artistDao.getArtistsPage(limit, offset).map { entity ->
                // The unknown artist is stored as "", which a car would draw as an empty row.
                val title = entity.name.ifBlank { service.getString(R.string.unknown_artist) }
                items.browsable("$BROWSE_ARTISTS/${entity.id}", title, MediaMetadata.MEDIA_TYPE_ARTIST)
            }

            BROWSE_PLAYLISTS -> playlistDao.getPlaylistsPage(limit, offset).map { entity ->
                items.browsable("$BROWSE_PLAYLISTS/${entity.id}", entity.name, MediaMetadata.MEDIA_TYPE_PLAYLIST)
            }

            else -> nestedChildren(parentId, bounds)
        }
    }

    suspend fun item(mediaId: String): MediaItem? =
        mediaId.toLongOrNull()?.let { trackDao.getTrackById(it) }?.let(items::playable)

    private suspend fun nestedChildren(parentId: String, bounds: BrowsePage): List<MediaItem> {
        if (parentId.substringBefore('/') == BROWSE_COMPOSERS) {
            val composer = Uri.decode(parentId.substringAfter('/'))
            val ids = trackOrders.observeComposer(composer).first().ids.asList().page(bounds)
            return trackOrders.rows(ids).inIdOrder(ids).map(items::playable)
        }
        val id = parentId.substringAfter('/').toLongOrNull() ?: return emptyList()
        val tracks = when (parentId.substringBefore('/')) {
            BROWSE_ALBUMS -> trackDao.getTracksByAlbumIdPage(id, bounds.limit, bounds.offset)
            BROWSE_ARTISTS -> trackDao.getTracksByArtistIdPage(id, bounds.limit, bounds.offset)
            BROWSE_PLAYLISTS -> playlistTracks(id, bounds.offset, bounds.limit)
            else -> emptyList()
        }
        return tracks.map(items::playable)
    }

    /** A smart playlist lists its stored result, so the first page refreshes it; later pages page that result. */
    private suspend fun playlistTracks(playlistId: Long, offset: Int, limit: Int): List<TrackEntity> {
        if (offset == 0 && playlistDao.getByIdOnce(playlistId)?.isSmart == true) {
            playlistRepository.refreshSmartPlaylist(playlistId)
        }
        return trackDao.getTracksByPlaylistIdPage(playlistId, limit, offset)
    }

    /** As the composers tab lists them, by COMPOSERSORT; none at all hides the node. */
    private suspend fun composers(): List<ComposerWithCount> =
        trackRepository.getComposersWithCount().first().sortedBy { (it.sortName ?: it.name).toSortKey() }

    private suspend fun rootChildren(): List<MediaItem> = listOfNotNull(
        items.browsable(
            BROWSE_RECENTLY_PLAYED,
            service.getString(R.string.playlist_recently_played),
            MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
        ),
        items.browsable(
            BROWSE_FAVORITES,
            service.getString(R.string.playlist_favorites),
            MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
        ),
        items.browsable(
            BROWSE_ALL_TRACKS,
            service.getString(R.string.tab_tracks),
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        ),
        items.browsable(BROWSE_ALBUMS, service.getString(R.string.tab_albums), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
        items.browsable(
            BROWSE_ARTISTS,
            service.getString(R.string.tab_artists),
            MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
        ),
        items.browsable(
            BROWSE_COMPOSERS,
            service.getString(R.string.tab_composers),
            MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
        ).takeIf { composers().isNotEmpty() },
        items.browsable(
            BROWSE_PLAYLISTS,
            service.getString(R.string.nav_playlists),
            MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
        ),
    )

    companion object {
        const val BROWSE_ROOT = "root"
        const val BROWSE_RECENTLY_PLAYED = "recently_played"
        const val BROWSE_FAVORITES = "favorites"
        const val BROWSE_ALL_TRACKS = "all_tracks"
        const val BROWSE_ALBUMS = "albums"
        const val BROWSE_ARTISTS = "artists"
        const val BROWSE_COMPOSERS = "composers"
        const val BROWSE_PLAYLISTS = "playlists"

        private const val BROWSE_RECENT_LIMIT = 50

        // Android Auto content-style hints (androidx.media constants, declared here to avoid the dep).
        private const val CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        private const val CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        private const val CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
        private const val CONTENT_STYLE_LIST = 1
        private const val CONTENT_STYLE_GRID = 2
    }
}
