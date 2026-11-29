package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** The narrow one behind "add to playlist": which playlists already hold what is being added. */
@HiltViewModel
class PlaylistPickerViewModel @Inject constructor(private val playlistRepository: PlaylistRepository) : ViewModel() {

    /** One track is followed live; a selection is read once, since it cannot change under the open sheet. */
    fun playlistsHolding(trackIds: List<Long>): Flow<Set<Long>> = when (trackIds.size) {
        0 -> flow { emit(emptySet()) }
        1 -> playlistRepository.observePlaylistIdsContaining(trackIds.single())
        else -> flow { emit(playlistRepository.playlistIdsContainingAll(trackIds)) }
    }
}
