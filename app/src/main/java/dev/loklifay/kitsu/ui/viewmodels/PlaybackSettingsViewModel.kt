package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.service.PlaybackManager
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Playback settings that have to be heard to be judged. */
@HiltViewModel
class PlaybackSettingsViewModel @Inject constructor(
    private val playbackManager: PlaybackManager,
    private val trackDao: TrackDao,
) : ViewModel() {

    /**
     * Runs the current track up to where its fade begins; a skip cancels the crossfade.
     * With nothing playing, two random tracks are started first.
     */
    fun previewCrossfade() {
        viewModelScope.launch {
            val state = playbackManager.playbackState.value
            if (state.currentTrack != null) {
                if (!state.isPlaying) playbackManager.play()
                playbackManager.previewCrossfade()
                return@launch
            }

            val tracks = trackDao.getRandomTracks(2)
            if (tracks.size < 2) return@launch
            playbackManager.queue.playTracks(tracks.map { it.toDomain() }, 0)
            delay(QUEUE_SETTLE_MS)
            playbackManager.previewCrossfade()
        }
    }

    private companion object {
        /** The queue is set asynchronously; an earlier preview would follow the old queue. */
        const val QUEUE_SETTLE_MS = 500L
    }
}
