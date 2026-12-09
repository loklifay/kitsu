package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.ArtistDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.PlaybackSourceType
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable

/**
 * A queue's [PlaybackSource] as a `.ks` carries it: collections by name or path, since a row id means
 * another collection on another device. What no longer resolves plays from the library.
 */
@Singleton
class PortableSources @Inject constructor(
    private val folderDao: FolderDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val playlistDao: PlaylistDao,
) {

    suspend fun export(encoded: String): SourceExport? {
        val source = PlaybackSource.decode(encoded)
        val type = source.type.name
        return when (source.type) {
            PlaybackSourceType.LIBRARY -> null

            PlaybackSourceType.GENRE, PlaybackSourceType.COMPOSER, PlaybackSourceType.SYSTEM_PLAYLIST,
            PlaybackSourceType.SEARCH, PlaybackSourceType.LIBRARY_FILTER,
            -> SourceExport(type, source.key)

            PlaybackSourceType.FOLDER -> folderDao.getByIdOnce(source.id)?.let { SourceExport(type, it.path) }

            PlaybackSourceType.ALBUM -> albumDao.getByIds(listOf(source.id)).firstOrNull()?.let {
                SourceExport(type, it.name, artist = it.artist, folder = it.folderPath)
            }

            PlaybackSourceType.ARTIST -> artistDao.getByIds(listOf(source.id)).firstOrNull()?.let {
                SourceExport(type, it.name)
            }

            PlaybackSourceType.PLAYLIST, PlaybackSourceType.SMART_PLAYLIST ->
                playlistDao.getByIdOnce(source.id)?.let { SourceExport(type, it.name) }
        }
    }

    /** Run after the playlists are restored, so a queue can point at one the same backup brought back. */
    suspend fun resolve(exported: SourceExport?): String =
        (exported?.let { find(it) } ?: PlaybackSource.Library).encode()

    /** Legacy backups: only a source addressed by its key still resolves to the same collection. */
    fun fromLegacy(encoded: String): String {
        val source = PlaybackSource.decode(encoded)
        return if (source.type in KEYED) source.encode() else PlaybackSource.Library.encode()
    }

    private suspend fun find(exported: SourceExport): PlaybackSource? {
        val type = PlaybackSourceType.entries.firstOrNull { it.name == exported.type } ?: return null
        return when (type) {
            PlaybackSourceType.LIBRARY -> PlaybackSource.Library

            PlaybackSourceType.GENRE, PlaybackSourceType.COMPOSER, PlaybackSourceType.SYSTEM_PLAYLIST,
            PlaybackSourceType.SEARCH, PlaybackSourceType.LIBRARY_FILTER,
            -> PlaybackSource(type, key = exported.key).takeIf { it.hasTarget }

            PlaybackSourceType.FOLDER -> folderDao.getByPath(exported.key)?.let { PlaybackSource.folder(it.id) }

            PlaybackSourceType.ALBUM -> (
                albumDao.getByIdentity(exported.key, exported.artist, exported.folder.orEmpty())
                    ?: albumDao.getByNameAndArtist(exported.key, exported.artist)
                )?.let { PlaybackSource.album(it.id) }

            PlaybackSourceType.ARTIST -> artistDao.getByName(exported.key)?.let { PlaybackSource.artist(it.id) }

            PlaybackSourceType.PLAYLIST, PlaybackSourceType.SMART_PLAYLIST -> playlistDao.getByName(exported.key)?.let {
                if (it.isSmart) PlaybackSource.smartPlaylist(it.id) else PlaybackSource.playlist(it.id)
            }
        }
    }

    private companion object {
        val KEYED = setOf(
            PlaybackSourceType.LIBRARY,
            PlaybackSourceType.GENRE,
            PlaybackSourceType.COMPOSER,
            PlaybackSourceType.SYSTEM_PLAYLIST,
            PlaybackSourceType.SEARCH,
            PlaybackSourceType.LIBRARY_FILTER,
        )
    }
}

/** [key] is the name, path or key that finds the collection; an album adds its [artist] and [folder]. */
@Serializable
data class SourceExport(val type: String, val key: String = "", val artist: String? = null, val folder: String? = null)
