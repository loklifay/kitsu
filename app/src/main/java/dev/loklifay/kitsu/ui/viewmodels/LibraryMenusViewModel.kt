package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What a library collection's menu acts on; [source] is what playing it reports. */
sealed interface MenuSubject {
    val source: PlaybackSource

    data class OfAlbum(val album: Album) : MenuSubject {
        override val source get() = PlaybackSource.album(album.id)
    }

    data class OfArtist(val artist: Artist) : MenuSubject {
        override val source get() = PlaybackSource.artist(artist.id)
    }

    data class OfGenre(val genre: String) : MenuSubject {
        override val source get() = PlaybackSource.genre(genre)
    }

    data class OfComposer(val composer: String) : MenuSubject {
        override val source get() = PlaybackSource.composer(composer)
    }

    /** A folder's own tracks, or its whole branch when it holds none of its own. */
    data class OfFolder(val folder: Folder) : MenuSubject {
        override val source get() = PlaybackSource.folder(folder.id)
    }
}

/**
 * Loads what the album, artist, genre, composer and folder menus act on.
 * Narrow, so a list offering the menus starts no library flows; loads outlive the menu's closing.
 */
@HiltViewModel
class LibraryMenusViewModel @Inject constructor(
    private val folderRepository: FolderRepository,
    private val trackRepository: TrackRepository,
    private val artistRepository: ArtistRepository,
    private val trackOrders: TrackOrderRepository,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    suspend fun tracksOf(subject: MenuSubject): List<Track> = when (subject) {
        is MenuSubject.OfAlbum -> trackRepository.getTracksByAlbumId(subject.album.id).first()

        is MenuSubject.OfArtist -> trackRepository.getTracksByArtistId(subject.artist.id).first()

        is MenuSubject.OfGenre -> trackRepository.getTracksByGenre(subject.genre).first()

        is MenuSubject.OfComposer -> trackRepository.getTracksByComposer(subject.composer).first()

        is MenuSubject.OfFolder -> if (subject.folder.trackCount > 0) {
            trackRepository.getTracksByFolderId(subject.folder.id).first()
        } else {
            folderRepository.tracksUnder(subject.folder.id)
        }
    }

    /** [tracksOf] as ids, read without the rows wherever the subject may be the whole library. */
    suspend fun idsOf(subject: MenuSubject): LongArray = when (subject) {
        is MenuSubject.OfAlbum -> trackOrders.observeAlbum(subject.album.id).first().ids

        is MenuSubject.OfArtist -> trackOrders.observeArtist(subject.artist.id).first().ids

        is MenuSubject.OfGenre -> trackOrders.observeGenre(subject.genre).first().ids

        is MenuSubject.OfComposer -> trackOrders.observeComposer(subject.composer).first().ids

        is MenuSubject.OfFolder -> if (subject.folder.trackCount > 0) {
            trackOrders.observeFolder(subject.folder.id).first().ids
        } else {
            folderRepository.trackIdsUnder(subject.folder.id)
        }
    }

    suspend fun trackIdsUnder(folderId: Long): LongArray = folderRepository.trackIdsUnder(folderId)

    fun withTracks(subject: MenuSubject, onEmpty: () -> Unit, block: (List<Track>) -> Unit) {
        viewModelScope.launch {
            val tracks = tracksOf(subject)
            if (tracks.isEmpty()) onEmpty() else block(tracks)
        }
    }

    fun withIds(subject: MenuSubject, onEmpty: () -> Unit, block: (List<Long>) -> Unit) {
        viewModelScope.launch {
            val ids = idsOf(subject)
            if (ids.isEmpty()) onEmpty() else block(ids.asList())
        }
    }

    fun withAlbumArtist(album: Album, block: (Long) -> Unit) {
        val name = album.albumArtist?.takeIf(String::isNotBlank) ?: album.artist ?: return
        viewModelScope.launch { artistRepository.getByName(name)?.let { block(it.id) } }
    }

    fun setFolderHidden(folderId: Long, hidden: Boolean) {
        applicationScope.launch { folderRepository.setHidden(folderId, hidden) }
    }
}
